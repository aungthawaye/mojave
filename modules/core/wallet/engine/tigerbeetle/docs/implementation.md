# Java implementation plan

The target package is org.mojave.core.wallet.engine.tigerbeetle. The [module POM](../pom.xml) inherits tigerbeetle-java 0.17.9 from the [modules POM](../../../../../pom.xml). Verify the actual Java API and server compatibility in the first integration test.

## Components

| Proposed component | Responsibility |
| --- | --- |
| TigerBeetleWalletOperationEngine | Implement WalletOperationEngine and AutoCloseable. Own one shared Client and expose account() and liquidity(). |
| WalletDbSettings | Validate the unsigned cluster ID, copy a nonempty list of replica addresses and require a configured nonzero ledger. |
| operation.AccountOperationsHandler | Delegate wallet creation. Keep terminate() unsupported for parity with MySQL. |
| operation.LiquidityOperationsHandler | Delegate deposit, withdraw, allocate, release, reserve and commit. |
| task.CreateHubAccounts, task.CreateWallet | Verify shared accounts and create linked wallet accounts. |
| task.DepositCash, task.WithdrawCash | Post external cash instructions and reconstruct receipts. |
| task.AllocateLiquidity, task.ReleaseLiquidity | Move funds between the wallet's Cash and Liquidity. |
| task.ReserveTransfer, task.CommitTransfer | Build and resolve linked payment pairs. |
| account.AccountCode, AccountIds, AccountReader | Define roles, derive account IDs and read current or historical balances. |
| transfer.TransferCode, TransferIds, TransferResultVerifier | Define journal codes, derive leg IDs and inspect every result in a linked chain. |
| support.Amounts, ErrorCodeResolver | Convert monetary units and translate engine errors into contract exceptions. |

Inject the shared client through constructors. Validate settings before opening it. Close it on initialization failure and once on shutdown. Tasks never own the client. Keep each business write in one request where atomicity is required.

## Data and error handling

- **Account identity.** Encode ledger, owner kind, wallet ID and account role into a stable unsigned 128-bit ID. Reserve separate Hub and wallet namespaces. Verify the bit allocation against actual WalletId bounds before freezing the format. Exclude zero and the maximum unsigned ID. Publish fixed test vectors for every role.
- **Transfer identity.** Use a fresh ID for each successful posting. Cash credits claim a deterministic ID as described in Phase 3. Reserve distinct namespaces for pending legs, resolution legs, markers and settlement postings. Both pending IDs must be derivable from the WalletOperationId returned by reserve(). Use a distinct resolution ID for each leg. Never reuse an ID across different payloads.
- **Amounts.** Match decimal(34,4). Convert BigDecimal to scale 4 with rounding prohibited, then use the exact unscaled integer. For ordinary transfers require 1 through 10^34 − 1 units. For example 1,000.1234 becomes 10,001,234. Decode with scale 4 and use signed arithmetic for net positions. The zero cutoff marker is an internal exception.
- **Metadata.** The three String arguments do not generally fit user_data_128, user_data_64 and user_data_32. Decide their allowed formats before implementing persistence. If arbitrary text must round-trip, persist it externally by account or operation ID and reconcile incomplete writes. Never silently truncate or present a hash as the original value.
- **Retries.** A new deposit call generates a new operation ID. Retain the original request IDs across transport retries. On uncertain completion look up the original records and verify the payload. Do not repeat an entire public call to repair a failed receipt read. Recovery across process restarts requires durable correlation with the original instruction.
- **Linked failures.** Inspect the full result set. Identify the underlying rejection before mapping generic linked failures. Distinguish an absent wallet from a missing Hub account or incomplete wallet, which require operational repair.

| Condition | Contract outcome |
| --- | --- |
| Duplicate wallet creation | DuplicateWalletIdException |
| Unknown wallet | WalletIdNotFoundException |
| Cash debit rejected on withdrawal or allocation | InsufficientCashException |
| Liquidity debit rejected on release or reservation | InsufficientLiquidityException |
| Missing or previously resolved reservation on a new commit | InvalidReservationException |
| Deposit or release exceeds the business balance ceiling | CashBalanceLimitExceededException |

TigerBeetle's unsigned range exceeds the MySQL balance ceiling. Validating an individual deposit does not cap the accumulated Cash balance. Phase 3 coordinates competing writers through a unique transfer ID per Cash credit total.

## Delivery and verification

Run integration tests against a real cluster. Use an independent inspection client to check both postings and balances. Compare the business results with the [MySQL engine tests](../../mysql/src/test/) after accounting for opposite Position signs.

| Phase | Deliverable | Acceptance checks |
| ---: | --- | --- |
| 1 | Settings, client, IDs, amounts and codes | Invalid settings, reserved IDs, exact scale, overflow, deterministic vectors, shutdown |
| 2 | Hub and wallet creation | Concurrent initialization, duplicate wallet, mismatched flags, all-or-none creation |
| 3 | Deposit and withdrawal | Concurrent debits, exact timestamp receipts, insufficient Cash, lost response |
| 4 | Allocation and release | Conservation of Cash plus Liquidity, release racing a reservation |
| 5 | Reserve and commit | No pending incoming spending, no partial legs, duplicate commit, wrong reservation |
| 6 | MySQL comparison and stress tests | Competing reservations never exceed available funds, total posted Position sums to zero after completed payments |
| 7 | Historical queries and cutoff | Empty history, common marker, pre-cutoff hold committed later, marker recovery |
| 8 | Settlement execution | Zero net, delayed cycles, spent receivables, duplicate IDs, partial batches, Hub reconciliation |

Phase 7 adds the shared position and settlement query interfaces. Settlement postings belong to Phase 8.

## Phase 1 implementation

The engine opens one native client and closes it idempotently. Use try-with-resources or a managed close callback. Phase 2 adds synchronous Hub provisioning at construction. Phase 3 supports deposit and withdrawal. Phase 4 adds allocation and release. Phase 5 adds reservation and commitment. Termination remains unsupported.

Account IDs use the following fields from most to least significant. The account code distinguishes Hub and wallet owners, including a wallet with ID zero.

| Bits | Value |
| --- | --- |
| 127–112 | Zero |
| 111–80 | Nonzero unsigned ledger represented by a Java int |
| 79–64 | Account code |
| 63–0 | Raw WalletId long bits, or zero for Hub accounts |

For ledger 104 and wallet 42 the Cash ID is 0x6807d1000000000000002a. TigerBeetlePhaseOneTest pins all six roles. Use UInt128.asBytes for the client boundary.

TransferIds shifts the generated UInt128.id() left four bits and assigns the low nibble. The generator rejects overflow instead of discarding high bits. This allows 44 timestamp bits and all 80 random bits of the current generator. Review this format if the client changes its ID layout.

| Tag | Meaning |
| ---: | --- |
| 1 | Standalone posted instruction |
| 2 | Reservation reference |
| 3, 4 | Pending send and receive |
| 5, 6 | Commit send and receive |
| 7 | Cash credit |
| 8 | Settlement cutoff |
| 9 | Settlement posting |
| 10 | Settlement ordering marker |

The reservation reference and its four legs share the same upper 124 bits. Persist the reference to reconstruct the legs after restart. Tag 8 identifies a cutoff. Tags 9 and 10 are reserved for [settlement execution](settlement.md#tigerbeetle-ordering-and-retries). Tags 11–15 remain unassigned.

## Phase 2 implementation

Construction requires a reachable cluster. CreateHubAccounts checks both IDs, creates only missing accounts and verifies the final pair after the write. Initialization closes the client on failure. AccountSet checks the ledger, role and flags while ignoring the request's LINKED bit.

AccountOperationsHandler delegates create() to CreateWallet. A single linked request creates all four accounts in [wallet order](wallet.md). The final creation timestamp is the engine reference. On an ID collision, read the complete set. A compatible set yields DuplicateWalletIdException even if the caller supplies different metadata. A partial set or incompatible definition yields IllegalStateException. Never fill gaps in a partial wallet automatically.

For account creation, the domain owns the original tag and name. Each wallet account stores the same non-reversible fingerprint in user_data_128. Encode each of the three inputs in order as a signed big-endian 32-bit byte count followed by UTF-8 bytes. Use −1 for null and 0 for empty. Take the first 16 bytes of SHA-256 over that sequence. The engine cannot recover the strings or retain an arbitrary third string separately. Cash transfers use the same encoding.

## Phase 3 implementation

DepositCash reads cumulative Cash credits C and debits D together. It rejects a deposit of x units if C − D + x exceeds 10^34 − 1. It then attempts a single Hub Cash to wallet Cash posting. Its ID uses the first 124 SHA-256 bits over the concatenated 16-byte TigerBeetle encodings of the Cash account ID and C, followed by tag 7.

All concurrent deposits seeing C compete for one transfer ID. TigerBeetle accepts at most one. After a definitive ID conflict, the loser reads again and rechecks the ceiling. It retries only if C advanced. A withdrawal can only increase the available headroom. A withdrawal followed by another deposit never reuses an old ID because cumulative credits never decrease.

**Every Cash credit must follow this rule**, including liquidity releases. Direct external credits bypass it. Contended wallets may need several round trips. The public deposit API remains non-idempotent. An unknown outcome requires reconciliation before resubmission. A candidate ID alone cannot identify the winning caller when several callers propose the same deposit.

WithdrawCash uses a fresh posted transfer ID and relies on the Cash debit restriction. Both tasks use the posted transfer timestamp to read exact Cash history. The original amounts and balances use scale four. Receipt time preserves nanoseconds.

When the posting succeeds but the history read fails, catch CashReceiptUnavailableException and call engine.recoverCashReceipt(walletId, exception.operationId()). This TigerBeetle-specific read verifies ledger, direction, code, flags and wallet before rebuilding the historical receipt. It never submits a transfer. An interruption during submission has an unknown outcome and is distinct from a confirmed posting.

## Phase 4 implementation

AllocateLiquidity posts one Cash debit and Liquidity credit with a fresh operation ID and the allocation metadata fingerprint. ReleaseLiquidity reverses the direction with a new posting. Each returns its actual TigerBeetle transfer ID. Neither touches Hub accounts, Position or Settled Position.

Release checks posted Liquidity less pending debits. It excludes pending incoming credits. The precheck avoids spending a shared ID on a known failure. The Liquidity debit restriction enforces the rule again when the transfer executes, including races with new holds. A rejected debit raises InsufficientLiquidityException. The base policy still permits release of committed unsettled receipts.

CashCredit coordinates deposits and releases. When Cash would exceed decimal(34,4), both deposit and release raise CashBalanceLimitExceededException directly. MySQL checks the limit under the wallet row lock and signals 30006. No transfer posts in either case.

TigerBeetle can remember a failed release ID after insufficient funds. Only an explicit [IdAlreadyFailed](https://docs.tigerbeetle.com/reference/requests/create_transfers/#id_already_failed) response lets a writer move to the next candidate at the same cumulative Cash credits. Append the positive failure count as four big-endian bytes to the hash input. All writers try the same sequence from zero. A successful competing credit requires rereading balances and restarting the sequence for the new total. Never advance the sequence on a timeout or an unknown outcome.

## Phase 5 implementation

ReserveTransfer validates distinct wallets and the amount, fingerprints the three metadata fields and submits the two [payment legs](wallet.md) in one linked request. Each leg carries the same amount and fingerprint. The reservation reference identifies the pair through its derived IDs. No timeout or automatic cancellation is configured.

CommitTransfer looks up both pending records by derived ID. It verifies the ledger, codes, pending flags, owner and role of each account, distinct wallets, matching amounts and metadata. This prevents a reservation from another ledger being committed through this engine. The lookup validates identity. The linked POST_PENDING_TRANSFER pair enforces single resolution atomically, using AMOUNT_MAX for each leg. The first commitment posts both legs. A subsequent call raises InvalidReservationException.

LinkedPayment checks both results and reports the underlying rejection when the companion leg reports LinkedEventFailed. An interrupted write has an unknown outcome. Reconcile the derived pending and posting IDs before retrying. The reservation reference itself is never a transfer ID.

WalletUpdateId carries BigInteger through allocation, release, reservation, commitment and invalid-reservation error reconstruction. Existing 64-bit MySQL IDs remain valid. Consumers must preserve integer precision when parsing JSON. MySQL rejects references outside its signed BIGINT range.

## Phase 6 comparison and concurrency tests

[WalletEngineParityTest](../src/test/java/org/mojave/core/wallet/engine/tigerbeetle/WalletEngineParityTest.java) runs the same scenarios through both WalletOperationEngine implementations. The MySQL dependency is test-scoped. Independent readers inspect committed MySQL rows and TigerBeetle accounts. The tests compare Cash, posted Liquidity, pending outgoing Liquidity and Position at quiescent checkpoints. They negate MySQL Position to use the convention in the settlement design. Backend IDs and timestamps are engine-specific.

- Follow a payment from funding through reservation, commitment, release and withdrawal. Check receipts, rejection paths and exact balances.
- Reject self-transfers, nonpositive amounts, fractional units and out-of-range values before posting. Both engines use WalletAmount.normalize for decimal(34,4) validation.
- Fill Cash to its ceiling and verify that rejected deposits and releases leave funds unchanged.
- Race 64 one-unit requests against 16 units. Require 16 distinct accepted reservations and one successful commit per ID when each is submitted twice.
- Run three simultaneous payment streams A → B → C → A. Each sends 10.1234 per round. Verify distinct reservations, restored balances, zero outstanding holds and zero net positions. These are correctness checks. They do not establish a production throughput target.

## Phase 7 position and cutoff API

Both wallet engines implement the same API. Obtain the opening marker before accepting the first payment in a period. For subsequent periods use the previous closing marker as the opening marker.

```java
final var opening = engine.settlement().cutoff(openingWindowId);

// Wallet operations may continue while the window closes.
final var closing = engine.settlement().cutoff(closingWindowId);

final var current = engine.position().balance(walletId);
final var historical = engine.position().snapshot(walletId, closing.timestamp());

final var window = engine.settlement().calculate(
    walletId, opening.settlementWindowId(), closing.settlementWindowId());
```

- A live balance has timestamp zero. A snapshot requires a positive engine timestamp. Use a marker returned by that same engine for a stable boundary. Never pass a wall-clock value or another engine's timestamp.
- The cutoff operation is repeatable by SettlementWindowId. lookupCutoff reads without creating anything. Missing markers raise SettlementCutoffNotFoundException. Same or reversed boundaries are rejected.
- Historical reads of a known wallet before creation return zero. An unknown wallet raises WalletIdNotFoundException. A current balance or historical snapshot reports outstanding obligations through Position plus Settled Position. Window calculations use only the change in posted Position. Negative values are payable and positive values are receivable.
- TigerBeetle encodes the ledger and raw 64-bit window ID above tag 8. The native marker timestamp is in nanoseconds. Current reads use one lookup for the four account roles. Snapshot reads verify the roles and history flags and query both directions at the inclusive upper bound. Calculation reads only Position history.
- [MySQL history and cutoffs](../../mysql/history.md) use ordered event numbers within a wallet database. actionAt on both engines is the reporting time. Window membership uses the engine timestamp.
- Neither engine opens or closes a business window. Callers own the window sequence, participant roster and reconciliation. No Phase 7 operation posts settlement offsets.

## Phase 8 settlement execution

Both engines implement settlePayable, settleReceivable, lookupSettlement and reconcile. The shared WindowSettlementOperations validates the supplied amount and direction. SettlementWindowRange calculates from the two cutoffs and checks postings individually. SettlementJournal separates the MySQL transaction and TigerBeetle linked transfers from these shared rules. See [execution and recovery](settlement.md#execute-the-wallet-postings).

## Wallet domain history

The Wallet domain migration `V1_5__position_and_settlement_history.sql` adds three tables. Each Wallet domain database belongs to one engine ledger. Keep the engine database or cluster available for replay.

| Record | Key | When to write |
| --- | --- | --- |
| PositionHistory | Reservation ID | CommitTransferCommandHandler reads the committed pair after the engine confirms posting. A pending reservation has no entry. |
| WalletSettlementCutoff | Settlement window ID | Call WalletHistoryRecorder.recordCutoff after the engine creates the marker. |
| WalletSettlement | Operation ID, unique per wallet and closing window | Call WalletHistoryRecorder.recordSettlement after posting. It loads both cutoff receipts and saves all three records in one domain transaction. |

PositionHistory.changeFor returns a negative amount for the source and a positive amount for the destination. A payable increases Settled Position and a receivable decreases it. Use engine cutoffs for window membership. Reporting times can tie and the domain may receive records late.

The ledger commit and history transaction are independent. If a history write fails, replay recordTransfer with the reservation ID, recordCutoff with the window ID, or recordSettlement with the wallet and closing window IDs. These calls only read the engine. They check persisted values on replay and reject conflicting data. Concurrent first writes can race on a unique constraint. Retry the recorder in a fresh transaction after the winning write commits. Never reissue a payment to repair missing history.

## Phase 11 Wallet commands and queries

Use these contracts in-process or through the Wallet NATS requestor and replier. Call `execute(Input)` on commands and `get(Input)` on queries. Each contract declares the exact subject in `SUBJECT_NAME`. The new subscriptions use the NATS queue group `wallet`. All instances in that group must serve the same engine ledger and history database.

| Contract | Input | Result |
| --- | --- | --- |
| CreateSettlementCutoffCommand | Window ID | Durable cutoff and engine timestamp |
| SettlePayableCommand | Wallet, previous window, current window, positive amount | Payable receipt |
| SettleReceivableCommand | Same fields as payable | Receivable receipt |
| WalletBalanceQuery | Wallet and timestamp, zero for live | Cash, liquidity, reservations, Position and Settled Position |
| PositionHistoryQuery | Wallet, zero-based page and size from 1 through 500 | Signed committed changes, newest reporting time first, and total count |
| SettlementCutoffQuery | Window ID | Existing cutoff without creating one |
| SettlementPositionQuery | Wallet and both window IDs | Opening and closing Position for calculating the net |
| WalletSettlementQuery | Wallet and closing window | Existing engine settlement receipt |
| SettlementReconciliationQuery | Both windows and a nonempty list of distinct wallets | Totals and posting counts for the supplied roster |

Create the first cutoff before processing transfers. At the next cutoff, calculate each wallet's change, check totals across the entire roster, and post the matching direction only after settlement authorization. Skip zero changes. Reconcile the same roster. Wallet does not decide who participates, grant authorization, or close a business window. Queries leave monetary state unchanged. Position history may lag the engine during repair.

## Phase 12 Recovery and retries

Apply the Wallet domain Flyway migration `V1_6__history_recovery.sql` before starting the handlers. The three settlement commands and CommitTransferCommand persist an independent attempt before calling the engine. Each attempt contains only keys for a receipt lookup. A successful history transaction or a definitive rejection removes that attempt. An interrupted write leaves the attempt available for recovery.

The scheduled worker checks up to 50 due attempts per pass. The default delay is 30 seconds, configurable with `wallet.history.recovery.delay` in milliseconds. Claims use row locks with SKIP LOCKED. The retry delay grows from one minute to one hour. Every recovery call reads existing receipts and verifies any earlier history. It never executes a transfer or posts a settlement. To inspect unresolved attempts, run the following query against the Wallet domain database.

```sql
SELECT attempt_id, reservation_id, wallet_id, window_id, attempts, retry_at
FROM wlt_history_recovery
ORDER BY retry_at, attempt_id;
```

A crash before the engine call can leave an attempt with no receipt. Review persistent failures against the engine and the original request. Missing receipts remain queued for investigation. Direct engine calls and pre-migration operations have no queued attempt. Use the recorder methods above to backfill known IDs.

Retry a commit with the original reservation ID. A previously posted reservation succeeds only after the engine confirms the posting. Repeat a cutoff with the same window ID. Repeat a settlement with the same wallet, windows, amount and direction. A conflicting settlement fails. These guarantees do not extend to deposits or new reservations.

## Running the complete suite

Use Java 25, Maven, Python 3, MySQL 8.4, TigerBeetle 0.17.9 and nats-server. The [test runner](../src/test/python/run_wallet_tests.py) locates binaries on PATH or via MYSQLD, TIGERBEETLE, NATS_SERVER and MVN. It also checks ~/Tools/tigerbeetle/tigerbeetle. Run from the repository root.

```sh
python3 modules/core/wallet/engine/tigerbeetle/src/test/python/run_wallet_tests.py
```

The runner starts MySQL, TigerBeetle and NATS on loopback ports, runs the tests and stops all three before deleting the temporary directory. WalletNatsTest uses ledger 924 and dedicated wallet_nats schemas to verify the public APIs and recovery after injected database failures. It does not use the application database configuration. The default is 100 rounds per stream per engine. Set WALLET_TEST_ROUNDS=500 for 1,500 circular payments per engine. The comparison tests use ledger 920 and a dedicated wallet_test schema. WalletHistoryTest uses separate wallet_history_engine_test and wallet_history_test schemas to test migration, rollback and replay.

## Running only the TigerBeetle tests

Run from the repository root with Java 25. Supply the optional property only for a **fresh disposable cluster** with cluster ID zero. The tests write fixtures on ledgers 901–919 and 921–923 and expect ledger 104 to be empty. Without the property, replica-dependent tests are skipped.

```sh
mvn -f modules/pom.xml -pl :mojave-core-wallet-engine-tigerbeetle -am test \
    -Dtest=TigerBeetlePhaseOneTest,TigerBeetlePhaseTwoTest,TigerBeetlePhaseThreeTest,TigerBeetlePhaseFourTest,TigerBeetlePhaseFiveTest,TigerBeetlePhaseSevenTest,TigerBeetlePhaseEightTest -Dsurefire.failIfNoSpecifiedTests=false \
    -Dtigerbeetle.emptyReplica=127.0.0.1:3000
```

## TigerBeetle load test

Run from the repository root with Java 25, Maven, Python 3 and TigerBeetle 0.17.9. Set TIGERBEETLE to the executable if it is outside PATH and ~/Tools/tigerbeetle. The runner formats a temporary single-replica cluster, listens on loopback, and removes its data on exit. No application database or NATS server is needed.

```sh
python3 -B modules/core/wallet/engine/tigerbeetle/src/test/python/run_wallet_load.py
python3 -B modules/core/wallet/engine/tigerbeetle/src/test/python/run_wallet_load.py --parallel 10 --rounds 100 --warmup 10
```

Each worker repeatedly reserves and commits 10.1234 units along one fixed route in A → B → C → A. The default is one worker per route with 100 warmup and 1,000 measured transfers per worker. The second command uses ten workers per route. Both examples measure 3,000 transfers after 300 warmup transfers.

Use `--total` instead of `--rounds` to specify the measured count across all workers. This command runs 100,000 measured transfers with 30 workers after 3,000 warmup transfers.

```sh
python3 -B modules/core/wallet/engine/tigerbeetle/src/test/python/run_wallet_load.py --parallel 10 --total 100000 --warmup 100
```

The first workers take one extra transfer each when the total does not divide evenly. In this example A → B has 33,334 transfers and the other routes have 33,333 each. A ends down 10.1234 units and B ends up 10.1234 units.

Look for `TigerBeetle load:` in Maven output. Throughput counts completed reserve and commit pairs per second. Latency covers both calls together. Each worker waits for its current transfer to finish before starting another. Provisioning, warmup and balance checks are excluded. The test checks each wallet's expected liquidity and position changes, zero cash, zero reservations and zero settled position after warmup and measurement. A failed call or balance mismatch fails the test.

Results describe a local single-replica engine workload with three shared wallets. They exclude network messaging through NATS, domain history writes and multi-replica consensus. Keep the workload and machine conditions consistent when comparing builds.
