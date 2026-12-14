# Wallet operation engine and accounting

For the current wallet implementation see the [wallet engine guide](docs/README.md) and the [shared position and cutoff API](../tigerbeetle/docs/implementation.md#phase-7-position-and-cutoff-api).

## Previous engine design

TigerBeetleWalletOperationEngine implements WalletOperationEngine and exposes account(), fund()
and position(). Construct it with WalletDbSettings containing the cluster ID and replica
addresses. It creates and owns one Client shared by all operation implementations. The engine constructs TigerBeetleAccountOperations, TigerBeetleFundOperations and
TigerBeetlePositionOperations in the operation package. These delegate writes to focused task
classes and historical queries to the package-private TigerBeetlePositionReader. Fund operations
propagate task exceptions and interruptions unchanged; their callers own interruption handling.

## Configuration and lifecycle

```java
final var settings = new TigerBeetleWalletOperationEngine.WalletDbSettings(
    BigInteger.ZERO, List.of("127.0.0.1:3000"));

try (final var engine = new TigerBeetleWalletOperationEngine(settings)) {
    // Use engine.account(), engine.fund() and engine.position().
}
```

Cluster IDs must fit an unsigned 128-bit integer; replica addresses must be nonempty and
nonblank. Settings copy the address list so callers cannot mutate the engine configuration.
The engine registers a JVM shutdown hook that closes its owned Client. Explicit close is
synchronized and idempotent, closes the Client once, and removes the hook when shutdown has
not already started. Construction failures after client creation also close the Client.

For a Spring-managed bean, allow Spring's inferred close destroy method or explicitly set
@Bean(destroyMethod = "close"). This releases the Client when the application context closes;
the JVM hook also covers standalone usage. Operation classes and tasks accept
a Client directly, but do not own or close it. Tests keep a separate inspection/funding Client
and close it independently from the engine.

Each wallet and currency has three business accounts plus one internal account, created atomically:

| Role | Posted value | Purpose |
| --- | --- | --- |
| BALANCE | credits − debits | Actual funds |
| CAPACITY | credits − debits | Configured net outgoing limit |
| POSITION | capacity + debits − credits | Net outgoing funds; may be negative |
| FUNDING_GUARD | credits − debits = balance − capacity | Signed internal check account |
| RESERVATION_GUARD | credits − debits = negative unresolved reservation count | Atomic closure guard |

Position credits include the configured capacity allowance. Use
`capacity(walletId, signedAmount, currency)` to adjust both CAPACITY and POSITION's allowance
atomically. Positive amounts increase capacity; negative amounts reduce it. Zero and values
outside the project's decimal precision/scale are rejected. The method returns a TransferId.
Business position and BALANCE remain unchanged by capacity adjustments.

Reducing capacity cannot take it below zero or below posted position plus pending outgoing
reservations. Pending incoming position credits do not offset that obligation. The checks
are enforced inside TigerBeetle's linked transfers, including under concurrent requests.

Shared, currency-specific capacity and position counterparties are provisioned during wallet
creation. Existing matching counterparties are reused. Capacity adjustments reference them
without creating accounts. New wallets start with zero funds and zero capacity; external
balance funding uses the deposit operation, including in integration tests.

`transfer` links a BALANCE transfer with an equal POSITION transfer from source to destination.
`reserve` creates the same pair as linked pending transfers. `commit` posts both reservations
in one linked chain. These operations never change CAPACITY.

Both BALANCE and POSITION use `DEBITS_MUST_NOT_EXCEED_CREDITS`. TigerBeetle enforces:

- Amount ≤ posted balance − pending outgoing balance.
- Position + pending outgoing position + amount ≤ capacity.

Pending incoming funds and position credits do not increase spendable funds or allowance.
Committing removes the pending amounts and posts them without consuming allowance twice.
Business position before commitment excludes pending entries; reserved outgoing exposure is
shown separately. There is no application-side read/check/write enforcement race.

For balance 1,000, capacity 700 and position 0: sending 700 leaves balance 300 and position 700.
Receiving 200 then leaves balance 500 and position 500, allowing another 200 to be sent.

## Posting rules

Every entry below has an equal debit and credit within its role's currency ledger. Balance
and position are different ledgers; a linked chain makes their results atomic across ledgers.

| Operation | BALANCE entries | POSITION entries | CAPACITY entries |
| --- | --- | --- | --- |
| Transfer A → B, amount x | Posted debit A, credit B | Posted debit A, credit B | None |
| Reserve A → B, amount x | Pending debit A, credit B | Pending debit A, credit B | None |
| Commit reservation | Post full pending balance entry | Post full pending position entry | None |
| Increase capacity by x | None | Debit shared position counterparty, credit wallet | Debit shared capacity counterparty, credit wallet |
| Decrease capacity by x | None | Debit wallet, credit shared position counterparty | Debit wallet, credit shared capacity counterparty |

Reserve and rollback use two entries. Transfer and commit also mirror posted movement in
FUNDING_GUARD. Capacity changes mirror the opposite delta in that account; increases add an
atomic invariant check. All entries except the last have LINKED set. Wallet creation links
five accounts.
The result verifier checks every entry and reports the substantive rejection before generic
LinkedEventFailed statuses. It never treats a partial or failed chain as successful.

Commit uses POST_PENDING_TRANSFER and AMOUNT_MAX for both entries. TigerBeetle inherits their
accounts, ledger, code and metadata from the pending entries. No new debit allowance is
required: pending amounts become posted amounts. Rollback uses two linked VOID_PENDING_TRANSFER entries to release both reservations and
returns the final resolution timestamp. Reservations have no automatic timeout.

Termination checks that both pending sides are empty, then freezes all five wallet accounts in a linked chain of zero-amount closing pending
transfers. It preserves funds, capacity, obligations and history; it is not a payout or settlement.
Outstanding reservations atomically reject termination. Resolve them before closing. Terminated wallets remain in position snapshots so outstanding obligations do not disappear.

## Why capacity is mirrored in Position

TigerBeetle cannot enforce an inequality involving the balances of two separate accounts.
Mirroring capacity in Position credits makes the limit an ordinary account constraint.
Let C be configured capacity, P be business position, and R be pending outgoing position:

```text
P = C + position.debits_posted - position.credits_posted
position.debits_posted + position.debits_pending <= position.credits_posted
therefore P + R <= C

available balance = balance.credits_posted - balance.debits_posted - balance.debits_pending
available allowance = C - P - R
maximum outgoing amount = min(available balance, available allowance)
```

These formulas assume every amount uses the same unit within the currency; see the units
issue below. Capacity changes must always update its mirror, or the business position formula
and the enforced allowance will diverge. Never update only one of the two accounts.

Increasing C by x also increases Position credits by x, so P stays unchanged. Reducing C by
x increases Position debits by x, again leaving P unchanged. On reduction, the Capacity debit
constraint prevents C from becoming negative, and the Position debit constraint enforces
C after reduction ≥ P + R. Pending receipts do not count toward this check.

Example: capacity 700, posted obligation 500 and pending outgoing 100 permit a reduction of
100, leaving capacity 600. A reduction of 101 fails and changes neither account. After the
reservation commits, posted obligation is 600 and pending outgoing is zero.

## Reading reservation state

For A initially holding balance 1,000, capacity 700 and position 0:

| State | Posted balance | Business position | Pending outgoing | Available funds | Available allowance |
| --- | ---: | ---: | ---: | ---: | ---: |
| Initial | 1,000 | 0 | 0 | 1,000 | 700 |
| Reserve 500 | 1,000 | 0 | 500 | 500 | 200 |
| Commit 500 | 500 | 500 | 0 | 500 | 200 |
| Receive posted 200 | 700 | 300 | 0 | 700 | 400 |

Pending outgoing in this table is the same amount on BALANCE and POSITION. Incoming pending
credits are visible separately, but cannot fund another outgoing operation. A negative
business position means net receipts exceed outgoing transfers; it can make available
allowance greater than configured capacity, while the balance constraint still applies.

## Amount units

TigerBeetle stores unsigned integer amounts. Capacity, reserve and transfer all encode amounts
with currency.getScale() and RoundingMode.UNNECESSARY; commit inherits the pending integer
amount. Snapshots decode using the same currency scale. Precision is limited by
CurrencyDecimal.PRECISION. For USD, 1.00 is 100 integer units in every operation.

Earlier versions mixed the fixed four-decimal scale with currency-specific scales. Existing
postings are immutable and are not rescaled by this change. Deploy against consistently encoded
ledgers, or perform an explicit migration before interpreting historical positions in money units.

## Position snapshots at time T

PositionOperations provides:

- capacity(walletId, amount, currency): adjust configured capacity and its mirror.
- getAll(currency): capture a committed database cutoff and return a PositionSnapshot.
- getAll(currency, timestamp): return the same historical view at an explicit inclusive cutoff.

PositionSnapshot contains currency, the exact cutoff timestamp, and an immutable list of
WalletPosition(walletId, amount), sorted by wallet ID. Positive positions are net outgoing
obligations; negative positions are net receipts. The exact decimal sum is zero per currency.
Pending reservations are excluded from these posted positions. Do not sum different currencies.

TigerBeetle timestamps are nanoseconds since Unix epoch, not milliseconds. Use a snapshot's
timestamp or a TigerBeetle operation timestamp; do not pass System.currentTimeMillis(). Zero
means the empty pre-history snapshot. T beyond observed committed history is rejected, rather
than returning a result that could change when future writes arrive.

The reader first enumerates POSITION wallet accounts created by T, including accounts with no
fund movements and accounts that have since closed. It then pages through POSITION ledger
transfers with fund code 1 and timestamp ≤ T. Immediate postings and POST_PENDING_TRANSFER
entries add the amount to the source and subtract it from the destination. Pending and void
entries are skipped. Capacity adjustments (code 2) and closure entries (code 3) are excluded.

This replay gives the business position directly without combining mutable current balances
or reading CAPACITY and POSITION at different times. It also avoids a false position when T
falls between the two events of a linked capacity adjustment. A fixed cutoff remains stable
while new writes arrive. Every posted fund entry contributes equal and opposite changes, and
the reader checks the exact total before returning. Missing wallet endpoints or unexpected
account namespaces fail the query instead of returning a partial view. The per-wallet result
is based on the immutable event history, not adjusted afterwards to force the total to zero.

These guarantees require the managed posting protocol: all business position movements must
use fund code 1, both endpoints must be wallet POSITION accounts, and administrative allowance
changes must use code 2. Imported/backdated writes and direct external edits outside this
protocol are not supported. All pages share the same fixed cutoff. The first implementation
replays history on every query (linear in wallets plus fund events); it has no checkpoints or
cache and is intended for correctness before query-performance optimization.

Optional description and userData1/2/3 in the FundOperations contract are fingerprinted into
user_data_128 on both entries. Original strings are not stored in TigerBeetle and must be kept
in the application's transaction store. user_data_64 contains the business transaction ID.

## IDs and compatibility

Account IDs include wallet ID, currency and role; each role has a separate currency ledger.
The two-argument `accountId` and `ledger` methods refer to BALANCE.

| ID portion | Encoding |
| --- | --- |
| Wallet account lower 64 bits | Positive wallet ID |
| Wallet account upper 64 bits | 0x4D574F4100000000 OR role/currency ledger |
| Ledger | Role prefix OR the three currency letters packed into the low 24 bits |
| Role prefixes | BALANCE: 0x03000000; CAPACITY: 0x04000000; POSITION: 0x05000000; FUNDING_GUARD: 0x06000000; RESERVATION_GUARD: 0x07000000 |
| Shared counterparty | Same upper account encoding, lower 64 bits zero |

Shared counterparties are separate for each role and currency. BALANCE uses its counterparty
for external funding and closure; other counterparties balance allowance and mirror entries.
They use HISTORY without debit constraints. Wallet business accounts use HISTORY and
DEBITS_MUST_NOT_EXCEED_CREDITS, including CAPACITY to prevent negative configured limits.
FUNDING_GUARD has HISTORY without a balance constraint. Its shared zero-balance check account
uses lower 64 bits all ones and DEBITS_MUST_NOT_EXCEED_CREDITS.

For wallet-to-wallet and capacity operations, the public ID contains a positive Snowflake
value in a BigInteger. External funding uses the dedicated encoding described below.
The primary transfer (BALANCE for fund operations, CAPACITY for adjustments) has upper 64
bits zero; its companion POSITION transfer has upper 64 bits one, with the same Snowflake value in the lower half. Commit derives both pending IDs from
the reservation ID, so it needs no process-local mapping and works after restart.

Each reserve, transfer, commit or capacity call generates a fresh Snowflake ID, as requested. Business
transaction IDs in `user_data_64` are correlation fields, not deduplication keys. Repeating a
reserve, transfer or capacity call can apply the operation again. Repeating commit fails after the
reservation is posted. Those operations do not implement durable submission/retry recovery. Deposit and withdrawal
provide that behavior using their funding transaction ID.

Existing single-account wallets require explicit provisioning/migration of capacity and
position state. Old single-transfer reservations do not have a position companion and cannot
be committed by this implementation. No existing accounts or reservations are migrated.

## Failure and retry handling

Input failures are rejected before transfer submission: null values, nonpositive wallet or
business IDs, identical source/destination, invalid precision, or fractional units requiring
rounding. Fund amounts must be positive; capacity adjustments must be nonzero.

TigerBeetle rejections become IllegalStateException with the returned status. Interruption
propagates as InterruptedException. Neither exception is proof that an uncertain submission
was not applied. Do not blindly retry with a fresh ID after a transport failure. Recovery
requires a durable submission ID and lookup/reconciliation, which these operations do not yet
provide. Deposit and withdrawal can instead be retried with identical input and transaction ID. Application access controls must distinguish capacity administration from ordinary
wallet transfers; the helper itself does not authorize callers.

## Local integration tests

The tests use cluster 0 at 127.0.0.1:3000 and create uniquely identified test accounts.
They are disabled unless explicitly enabled:

```sh
mvn -f modules/pom.xml -pl :mojave-core-wallet-engine-tigerbeetle -am test \
  -Dtest=TigerBeetleWalletOperationEngineFullTest -Dtigerbeetle.integration=true \
  -Dsurefire.failIfNoSpecifiedTests=false -Dlicense.skipUpdateLicense=true
```

References: [account constraints](https://docs.tigerbeetle.com/reference/account/) and
[linked events](https://docs.tigerbeetle.com/coding/linked-events/).

## FullTest concurrent three-wallet scenario

FullTest runs two scenarios: immediate transfers and reserve-then-commit. Each starts with
three newly created wallets in currency XXX (test currency). Wallet 1 is externally funded
with 300 and granted capacity 200. Wallets 2 and 3 start with zero balance and capacity;
all three start at position zero.

Every transfer is one unit. The first phase submits 200 transfers from wallet 1, split equally
between wallets 2 and 3. Once all succeed, the second phase submits 100 transfers from each
recipient back to wallet 1. Each phase uses 16 workers released by a shared start gate, checks
that calls overlap, and waits for every result with bounded timeouts. Worker failures fail
the test. There are 400 successful transfers per scenario.

| Stage | Wallet balances (1 / 2 / 3) | Posted positions (1 / 2 / 3) |
| --- | --- | --- |
| Initial | 300 / 0 / 0 | 0 / 0 / 0 |
| After 200 outgoing transfers | 100 / 100 / 100 | 200 / -100 / -100 |
| After 100 returns from each recipient | 300 / 0 / 0 | 0 / 0 / 0 |

Capacity remains 200 / 0 / 0 throughout. The test rejects one extra outgoing transfer after
phase one, verifies no pending entries remain, and checks all returned transfer IDs are unique.
The zero-capacity recipients can return their received funds because their negative positions
provide outgoing allowance.

Historical assertions replay the initial, first-phase and final timestamps after all transfers
finish. An additional cutoff at the 100th posted outgoing position entry calculates expected
positions from the actual concurrent execution order. Both the three-wallet position sum and
the currency-wide snapshot sum must be zero.

Run only these scenarios against local cluster 0 at 127.0.0.1:3000:

```sh
mvn -f modules/pom.xml -pl :mojave-core-wallet-engine-tigerbeetle -am test \
  -Dtest=FullTest -Dtigerbeetle.integration=true \
  -Dsurefire.failIfNoSpecifiedTests=false -Dlicense.skipUpdateLicense=true
```

## External funding and capacity coverage

FundOperations.deposit and withdraw return TransferId and change only the business balance.
Both record an external movement; neither executes an external bank payment. A shared BALANCE
counterparty per currency supplies the opposite entry. Deposit debits it and credits the wallet;
withdrawal debits the wallet and credits it. POSITION and CAPACITY do not change.

Withdrawal must leave posted balance >= capacity and also protect pending outgoing funds.
Increasing capacity requires the resulting capacity <= posted balance. These are per-operation
checks, not a universal invariant: ordinary transfers can leave balance below capacity.

FUNDING_GUARD tracks posted balance minus capacity, including every transfer and commit.
Reservations do not change it; commit loads the immutable reservation details and posts the
mirror in the same chain as both pending resolutions. Rollback has no posted effect.
Withdrawal and capacity increase use a linked pending balancing-credit probe from an empty
DEBITS_MUST_NOT_EXCEED_CREDITS control account, then void it. A negative guard value makes
that probe fail and rolls back the whole chain. No balance lookup decides whether funding is
allowed. The check follows TigerBeetle's balance-invariant transfer recipe:
https://docs.tigerbeetle.com/coding/recipes/balance-invariant-transfers/

Funding IDs use the business transaction ID in the lower 64 bits and namespace 10 in the upper
64 bits. Namespaces 11–13 hold the linked mirror/check records. Deposit and withdrawal share
this namespace, so a transaction ID cannot be reused for a different wallet, currency, action,
amount or metadata. Identical retries return the original posted ID, including after closure.
Metadata is compared through its existing 128-bit fingerprint; retain original text in the
application store. Other operations still generate fresh Snowflake IDs and are not retry-safe.

Existing wallets created before FUNDING_GUARD was introduced require an explicit backfill of
that account to posted balance minus capacity before using this version. Do not mix old writers
with new writers: old writers do not maintain the mirror. No automatic backfill is performed.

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

TigerBeetle mappings use the rejected entry index and typed CreateTransferStatus. LinkedEventFailed
is a rollback consequence and is skipped when locating the actual rejection. No post-failure
balance read is used to infer a cause, so concurrent operations cannot change the diagnosis.

### Fund-operation exception propagation

TigerBeetleFundOperations delegates without catching or converting exceptions. Transfer/reserve
business checks originate in TransferTask and ReserveTask; reservation resolution errors
originate in CommitTask and RollbackTask through TigerBeetleResults. Withdrawal checks
originate in WithdrawTask. Those concrete checked exceptions reach the
caller unchanged. Other engine rejections retain TransferRejectedException with its exact
CreateTransferStatus and batch index. Input errors retain their original exception types.
InterruptedException is declared by FundOperations and propagates unchanged; the caller owns
interruption handling. Generic checked failure declarations remain available for the MySQL
implementation, but the TigerBeetle fund adapter no longer constructs those wrappers.

## Source layout

- `task`: CreateTask, TerminateTask, CapacityTask, TransferTask, ReserveTask, CommitTask,
  RollbackTask, DepositTask and WithdrawTask. Each accepts the shared Client and exposes
  execute(...) with the operation's input and specific exceptions. Tasks do not own the Client.
- `task/CreateCounterpartiesTask`: provisions matching shared accounts before wallet creation.
- `task/FundingSupport` and `task/TigerBeetleFundingGuard`: package-private posting helpers.
- `component/TigerBeetleUtil`: only account, counterparty and transfer/reservation ID generation.
- `component/TigerBeetleLedger`, `TigerBeetleMetadata`, `TigerBeetleResults` and `AccountRole`:
  ledger encoding, metadata fingerprints, linked-result verification and account role definitions.
- `exception`: standalone TransferRejectedException and AccountCreationException, retaining
  their original engine status (and rejected entry index for transfers).

Account IDs, ledger values, posting order and exception semantics are unchanged by this split.
