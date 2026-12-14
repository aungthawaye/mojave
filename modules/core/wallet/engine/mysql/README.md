# MySQL wallet engines

For the current wallet implementation see the [MySQL history and cutoff guide](history.md) and the [shared position and cutoff API](../tigerbeetle/docs/implementation.md#phase-7-position-and-cutoff-api).

## Previous engine design

MySqlWalletOperationEngine implements the paired wallet operation model. The old single-wallet
engine, command adapters and Java tasks have been removed. Historical `mwe_*` migration files are
retained as database history only; the current engine does not load their migration location.

## Configuration and lifecycle

The new engine accepts its own nested WalletDbSettings(Connection, Pool), builds and owns a
HikariDataSource and JdbcTemplate, migrates its isolated schema, and constructs the operations.
Connection settings are URL, username, password, connection timeout, validation timeout,
maximum lifetime, idle timeout and keepalive time. Pool settings are name, minimum and maximum
size. There is no configurable autocommit flag: pooled connections
must use autocommit because each procedure call owns its complete transaction. Do not wrap
these operations in a Spring transaction or combine them into a caller-owned SQL transaction.

The engine implements AutoCloseable and registers a JVM shutdown hook. Explicit close is
synchronized/idempotent and removes the hook. Construction failures close the pool. For Spring,
use its inferred close destroy method or @Bean(destroyMethod = "close").

## Isolated migrations and data

SQL is staged in src/main/resources/all/migration2/wallet-engine/mysql:

- V2_1__wallet_operation_tables.sql creates the four mwo_* tables.
- V2_2__wallet_operation_helpers.sql creates focused locking, validation, movement and journal helpers.
- V2_3 through V2_9 each create one action procedure (listed below).
- V2_10 through V2_13 add external funding accounts, idempotency records, helpers, deposit and withdrawal.
- V2_14 adds the balance limit to capacity increases.

| Action | Procedure | Parameters after operation ID |
| --- | --- | --- |
| Create | sp_mwo_create | currency, wallet ID |
| Terminate | sp_mwo_terminate | currency, wallet ID |
| Capacity | sp_mwo_capacity | currency, wallet ID, signed amount |
| Transfer | sp_mwo_transfer | currency, source, destination, transaction ID, amount, text metadata |
| Reserve | sp_mwo_reserve | currency, source, destination, transaction ID, amount, text metadata |
| Commit | sp_mwo_commit | reservation ID |
| Rollback | sp_mwo_rollback | reservation ID |
| Deposit / Withdraw | sp_mwo_deposit / sp_mwo_withdraw | currency, wallet, transaction ID, amount, text metadata |

Each action has its own SQL file, transaction boundary, exception handler and result receipt.
Java calls these procedures through the corresponding task task. The common JDBC execution
helper only binds parameters and reads receipts; it does not dispatch actions. This sequence is for fresh installations. Databases that applied the earlier development
sequence need to be recreated or explicitly migrated before using these renumbered files.

Only the new engine scans classpath:migration2/wallet-engine/mysql. It uses the dedicated
flyway_mysql_wallet_operation_engine_history table. Baseline version 1 permits these version
2.x migrations to run in a schema already containing legacy tables. It never invokes old
procedures or migrates legacy balances into the new tables. Constructors run migrations only
when the new engine is instantiated. Production credentials need DDL privileges for that step,
or migrations must be provisioned through an equivalent deployment process.

| Table | Purpose |
| --- | --- |
| mwo_wallet | One row per (wallet_id, currency): posted balance, capacity, signed position, pending outgoing/incoming, status |
| mwo_reservation | Immutable participants/amount/metadata and a PENDING → COMMITTED or ROLLED_BACK lifecycle |
| mwo_operation | Append-only operation receipts and historical source/destination movements |
| mwo_clock | Committed timestamp watermark and write lock for each currency |

Money is stored as integer minor units in DECIMAL(39,0), converted exactly with currency.getScale().
For USD, 1.00 is 100 units. API amounts must fit CurrencyDecimal.PRECISION; no rounding is allowed.
SQL guards unsigned-128-bit magnitude bounds and reserves incoming numeric headroom. Business
position can be negative. IDs are positive Snowflake longs generated in Java before the procedure
call and exposed through BigInteger-backed TransferId/ReservationId records. For transfer and reserve, business transaction
IDs are correlation data. Deposit and withdrawal share a globally unique funding transaction
ID namespace: exact retries return the original receipt and conflicting reuse fails. Description and user-data strings are stored as
text; they are not fingerprinted as in the TigerBeetle adapter.

Foreign keys distinguish source and destination roles using SOURCE/DESTINATION suffixes. There
are no cascading deletes of wallet history. Audit columns are at the end of each entity table.

## Operation behavior

MySQL stores capacity and position directly in one row; it does not need TigerBeetle's mirrored
capacity allowance or shared counterparty accounts.

| Operation | Atomic effect |
| --- | --- |
| create | Insert a zero-valued ACTIVE wallet and creation event; duplicate wallet/currency fails |
| transfer | Source balance decreases and position increases; destination balance increases and position decreases |
| reserve | Source pending outgoing and destination pending incoming increase; posted values stay unchanged |
| commit | Resolve reservation, release both pending amounts, apply both posted movements |
| rollback | Resolve reservation and release both pending amounts; posted values stay unchanged |
| capacity | Apply signed delta to capacity only; zero adjustments fail |
| terminate | Mark CLOSED and retain balances, pending amounts, position and history |

Outgoing transfer and reserve checks:

    amount <= balance - pending_outgoing
    position + pending_outgoing + amount <= capacity

Capacity reduction checks:

    new_capacity >= 0
    new_capacity >= position + pending_outgoing

Incoming pending amounts never become spendable until committed. Closed participants prevent
new fund operations, commit, rollback and capacity changes, matching the current TigerBeetle
contract. Resolve outstanding reservations before termination. There is no automatic timeout.
Deposit and withdrawal record confirmed external funding; they do not invoke a bank or payout
provider. Both leave position and capacity unchanged. Withdrawal requires remaining posted
balance >= capacity and >= pending_outgoing. Capacity increases require new capacity <= posted
balance. These checks apply to those operations only: ordinary transfers may leave balance
below capacity, as before. Pending incoming funds never count as posted balance.

Funding uses mwo_funding to lock the transaction ID before the currency clock. Exact retries
return the original receipt even after account closure. Metadata comparisons are binary and
null-sensitive. Failed requests roll back their claim. mwo_external_funds records the opposite
signed balance movement in the same SQL transaction: deposit decreases it; withdrawal increases
it. Its counterpart entries can be reconstructed from the immutable DEPOSIT/WITHDRAW journal.
The integration tests now fund wallets through deposit.

## Transactions, concurrency and historical time

Each action procedure owns START TRANSACTION / COMMIT and rolls back and rethrows every SQL
failure, including errors raised by a nested helper. It validates state, locks relevant rows,
updates all participants, inserts history, and advances the clock in that same transaction.
Shared helpers never start, commit or roll back a transaction and must only be invoked from
an action procedure. Their responsibilities are:

- lock_clock: validate the operation/currency and obtain the monotonic currency timestamp.
- lock_wallet / lock_wallet_pair: validate active participants and lock in wallet-ID order.
- check_transfer: check outgoing funds/capacity and incoming numeric headroom.
- load_pending_reservation: load immutable reservation details and recheck pending state.
- release_reservation: release both holds and record the terminal reservation state.
- post_movement: apply the paired posted balance/position changes.
- record_operation: update audit fields, append the journal and advance the watermark.

The journal helper's action argument is audit data; it does not branch into business actions. A failure during history insertion rolls back earlier wallet
updates too. Commit and rollback recheck reservation status under the lock; only one can succeed.

All writes acquire the currency clock lock first. Wallet pairs are then locked in ascending
wallet-ID order. Different currencies can proceed independently; writes in the same currency
are serialized for the full operation. This is an explicit first-version throughput tradeoff
for simple, reliable historical cutoffs, not a claim of TigerBeetle-equivalent throughput.

Each event receives max(previous_timestamp + 1, database_epoch_microseconds * 1000). This is a
logical engine timestamp in nanosecond units, not a measurement of the exact wall-clock commit
instant. The watermark is published atomically with the event on commit. A writer waiting for
the lock cannot later publish an event behind a cutoff already returned to a reader. Snowflake
IDs are not used as snapshot timestamps. SQL writes outside this protocol invalidate guarantees.

position().getAll(currency) captures that committed watermark. getAll(currency,T) checks T is
not ahead of committed history, then queries immutable TRANSFER and COMMIT events through the
inclusive cutoff. Each event adds amount to the source and subtracts it from the destination.
Zero-position wallets created by T and closed wallets remain included. Pending reservations,
capacity adjustments and rollbacks do not affect posted position. The exact sum must be zero.
Timestamp zero returns an empty snapshot. One SQL statement reads the paired deltas consistently;
later committed writes have larger timestamps and cannot change a previous snapshot.

Every call generates a fresh operation ID. Repeating transfer/reserve/capacity can apply it again;
repeating commit/rollback fails on the resolved state. Do not blindly retry uncertain network
failures. Durable request-ID retry/recovery is not part of the current common contract. Domain
exceptions preserve the original SQL cause. No legacy callers or records are migrated by this
change; reconcile and explicitly migrate opening positions before switching real traffic.

## Integration tests

MySqlWalletOperationEngineIT is disabled unless mysql.wallet.integration=true. Use a disposable
MySQL 8.4 database; the suite creates migration tables, new wallet data and a legacy sentinel
used to verify isolation. It does not clear tables or drop the database.

```sh
mvn -f modules/pom.xml -pl :mojave-core-wallet-engine-mysql -am test \
  -Dtest=MySqlWalletOperationEngineIT -Dmysql.wallet.integration=true \
  -Dmysql.wallet.url=jdbc:mysql://127.0.0.1:33307/wallet_operation_test \
  -Dmysql.wallet.username=root \
  -Dsurefire.failIfNoSpecifiedTests=false -Dlicense.skipUpdateLicense=true
```

The URL/user/password properties default to the local disposable instance shown above with an
empty password.

The suite first applies the tables migration, then verifies the modular procedures migrate successfully.
It covers concurrent 200 outgoing one-unit transfers split between two recipients,
100 returns from each, and the same scenario with reserve/commit. Final balances are 300/0/0,
capacities 200/0/0 and positions 0/0/0. Additional cases cover limits, pending receipts, resolution
races, historical cutoffs, a blocked writer, journal failure rollback, currency separation,
metadata, migration isolation and shutdown.

## Business exceptions

Business-rule failures are specific subclasses of the existing checked operation exceptions,
so callers can catch a precise condition while existing broad catch blocks keep working.
The wallet ID, transaction ID or reservation ID is inherited from the parent exception and
getCause() retains the database rejection. Infrastructure failures and unmapped validation
errors keep their existing operation-level exception; they are not mislabeled as business rules.

| Condition | Exception |
| --- | --- |
| Resulting capacity below zero | NegativeCapacityException |
| Capacity below posted position plus pending outgoing obligations | CapacityBelowPositionException |
| Capacity increase above posted balance | CapacityExceedsBalanceException |
| Withdrawal exceeds balance available after reservations | InsufficientWithdrawalBalanceException |
| Withdrawal would leave posted balance below capacity | WithdrawalBelowCapacityException |
| Transfer/reserve exceeds available balance | InsufficientBalanceException |
| Transfer/reserve exceeds capacity allowance | CapacityReachedException |
| Reservation absent | ReservationNotFoundException |
| Reservation already committed or rolled back | ReservationAlreadyResolvedException |

If more than one rule fails, available-balance failure precedes capacity coverage for fund
operations. For capacity changes, negative capacity precedes obligation coverage, which
precedes the balance ceiling. Rejections leave all linked state unchanged.

V2_15 and V2_16 replace capacity/withdrawal procedures with distinct SQLSTATE 45000
reason codes. Earlier migrations remain unchanged. The Java mapper only recognizes these
explicit business signals; other SQL failures retain their generic wrapper.

## Operation task layout

MySqlWalletOperationEngine uses the `task` package for paired operations and the `command`
package for durable command execution:

- `CreateTask` and `TerminateTask` manage wallet accounts.
- `DepositTask`, `WithdrawTask`, `TransferTask`, `ReserveTask`, `CommitTask` and `RollbackTask`
  perform fund operations.
- `CapacityTask` adjusts capacity; `GetAllTask` reads current or historical position snapshots.

Each task takes JdbcTemplate through its constructor and exposes execute(...) with typed
wallet, currency, transaction and amount inputs. Tasks validate inputs, call the dedicated
procedure and return the contract result. They preserve the existing business exception mapping.
The operation classes delegate directly, without catching and rewrapping task exceptions.

Package-private helpers keep shared mechanics separate: ProcedureCall generates the operation
ID, binds JDBC parameters and reads the receipt; TaskInputs validates wallet IDs and converts
amounts into exact minor units; MySqlOperationErrors maps SQL business rejection codes. Helpers
do not start or commit transactions. Each stored procedure still owns its transaction, locks,
journal writes and rollback behavior. MySqlOperationStore has been removed.
