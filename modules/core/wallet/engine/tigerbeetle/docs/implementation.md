# TigerBeetle engine implementation

The [engine](../src/main/java/org/mojave/core/wallet/engine/tigerbeetle/TigerBeetleWalletOperationEngine.java) owns one shared TigerBeetle client. It initializes Hub Cash before exposing the account, liquidity and position handlers. Each handler delegates to a model on the same ledger. The engine closes its client on initialization failure or shutdown.

## Models and functions

[Ledger](../src/main/java/org/mojave/core/wallet/engine/tigerbeetle/ledger/Ledger.java) binds one client and ledger ID to a Hub and creates [Wallet](../src/main/java/org/mojave/core/wallet/engine/tigerbeetle/ledger/Wallet.java) references without IO. Each wallet holds the immutable identities of Cash, Liquidity and Position. The four stateless classes under `ledger.functions` execute the operations and define their own immutable receipt records.

| Function | Operations | Results |
| --- | --- | --- |
| [AccountFunction](../src/main/java/org/mojave/core/wallet/engine/tigerbeetle/ledger/functions/AccountFunction.java) | Initialize Hub Cash, create wallets and read current or historical balances | AccountReceipt, BalanceReceipt |
| [CashFunction](../src/main/java/org/mojave/core/wallet/engine/tigerbeetle/ledger/functions/CashFunction.java) | Deposit, withdraw and recover receipts | CashReceipt |
| [LiquidityFunction](../src/main/java/org/mojave/core/wallet/engine/tigerbeetle/ledger/functions/LiquidityFunction.java) | Allocate, release, recover receipts, reserve, commit and look up committed payments | LiquidityReceipt, ReservationReceipt, CommitmentReceipt |
| [PositionFunction](../src/main/java/org/mojave/core/wallet/engine/tigerbeetle/ledger/functions/PositionFunction.java) | Read historical positions and capture a [cutoff](cutoff.md) | Posted position, CutoffReceipt |

The operation handlers adapt engine receipts to the shared Wallet contract. The domain owns the reservation lifecycle in `wlt_transfer_reservation`. The engine owns the funds and generates the reservation ID.

Each successful payment uses four short Wallet domain transactions. The calls to the configured engine run outside these transactions.

1. Validate both wallets and save the reservation ID, source, destination, amount and currency as `REQUESTED`. The engine then places the hold.
2. Resolve the request as `RESERVED` or `REJECTED` with a version-checked update. An uncertain outcome remains `REQUESTED`. Investigate the existing ID before retrying because a new request generates a new ID.
3. Lock the confirmed reservation and persist `COMMITTING` with a retry deadline. The engine then posts the payment. TigerBeetle derives both pending IDs from the stored ID and posts both legs in one call. Only use this path for confirmed reservation details.
4. Lock the reservation, match the receipt, insert position history and mark the reservation `COMMITTED` atomically. Clear the retry deadline. A duplicate must match the durable engine receipt and recorded history.

### Recovery

If recording fails after posting, the reservation remains `COMMITTING`. The scheduled worker claims up to 50 due rows with `FOR UPDATE SKIP LOCKED`, sets the next retry deadline and releases the locks before querying the engine. The first deadline is 30 seconds after commit intent. Subsequent delays double from one minute up to one hour.

Recovery only reads durable receipts. If the process stopped before posting, retry the commit command with the same ID. A retry can post an outstanding hold or verify an already posted payment. Do not issue a second reserve command.

Older or unconfirmed reservations use the ID-only engine path to verify the pending pair. The legacy `wlt_history_recovery` queue still covers these attempts and any entries left by earlier versions. New confirmed transfers use the reservation row directly.

Account IDs and codes reside in `ledger.account`. Transfer IDs and codes reside in `ledger.transfer`. The binary encodings remain unchanged. The TigerBeetle-specific receipt exceptions live in `exception`.

## Liquidity receipts

The shared `allocate` and `release` methods still return operation IDs. Callers using a concrete `TigerBeetleWalletOperationEngine` can request the full receipt directly.

```java
final var allocation = engine.liquidity().allocateWithReceipt(
    walletId, new BigDecimal("500.0000"), null, null, null);

final var release = engine.liquidity().releaseWithReceipt(
    walletId, new BigDecimal("200.0000"));

final var recovered = engine.recoverLiquidityReceipt(walletId, release.operationId());
```

Each successful allocation or release reads one Liquidity history entry at the posting timestamp. The receipt contains the operation ID, wallet ID, positive amount, previous and current posted balances, and action time. Subtract the allocation or add the release to the current posted balance to reconstruct the previous balance. For example, releasing 200 from 500 with 100 reserved yields a receipt of 500 → 300. Available Liquidity is then 200.

If history is unavailable after a confirmed posting, catch `LiquidityReceiptUnavailableException` and retain `operationId()`. Use `engine.recoverLiquidityReceipt(walletId, operationId)` to validate the transfer and read the historical balance. Repeating the original instruction could move funds twice. An interrupted submission has an unknown outcome and requires reconciliation.

## Data and error handling

- **Account identity.** Encode ledger, owner kind, wallet ID and account role into a stable unsigned 128-bit ID. Reserve separate Hub and wallet namespaces. Verify the bit allocation against actual WalletId bounds before freezing the format. Exclude zero and the maximum unsigned ID. Publish fixed test vectors for every role.
- **Transfer identity.** Use a fresh ID for each successful posting. Cash credits claim a deterministic ID as described in Phase 3. Reserve distinct namespaces for pending and resolution legs. Both pending IDs must be derivable from the WalletOperationId returned by reserve(). Use a distinct resolution ID for each leg. Never reuse an ID across different payloads.
- **Amounts.** Match decimal(34,4). Convert BigDecimal to scale 4 with rounding prohibited, then use the exact unscaled integer. For ordinary transfers require 1 through 10^34 − 1 units. For example 1,000.1234 becomes 10,001,234. Decode with scale 4 and use signed arithmetic for net positions.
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

## Phase 1 implementation

The engine opens one native client and closes it idempotently. Use try-with-resources or a managed close callback. Phase 2 adds synchronous Hub provisioning at construction. Phase 3 supports deposit and withdrawal. Phase 4 adds allocation and release. Phase 5 adds reservation and commitment. Termination remains unsupported.

Account IDs use the following fields from most to least significant. The account code distinguishes Hub and wallet owners, including a wallet with ID zero.

| Bits | Value |
| --- | --- |
| 127–112 | Zero |
| 111–80 | Nonzero unsigned ledger represented by a Java int |
| 79–64 | Account code |
| 63–0 | Raw WalletId long bits, or zero for Hub accounts |

For ledger 104 and wallet 42 the Cash ID is 0x6807d1000000000000002a. TigerBeetlePhaseOneTest pins all four roles. Use UInt128.asBytes for the client boundary.

TransferIds shifts the generated UInt128.id() left four bits and assigns the low nibble. The generator rejects overflow instead of discarding high bits. This allows 44 timestamp bits and all 80 random bits of the current generator. Review this format if the client changes its ID layout.

| Tag | Meaning |
| ---: | --- |
| 1 | Standalone posted instruction |
| 2 | Reservation reference |
| 3, 4 | Pending send and receive |
| 5, 6 | Commit send and receive |
| 7 | Cash credit |

The reservation reference and its four legs share the same upper 124 bits. Persist the reference to reconstruct the legs after restart.

## Phase 2 implementation

Construction requires a reachable cluster. Hub.initialize() checks the Hub Cash ID, creates the account if missing and verifies it after the write. Initialization closes the client on failure. Account.verify() checks the ledger, role and flags while ignoring the request's LINKED bit.

AccountOperationsHandler delegates create() to Wallet.create(). A single linked request creates all three accounts in [wallet order](wallet.md). The final creation timestamp is the engine reference. On an ID collision, read the complete set. A compatible set yields DuplicateWalletIdException even if the caller supplies different metadata. A partial set or incompatible definition yields IllegalStateException. Never fill gaps in a partial wallet automatically.

For account creation, the domain owns the original tag and name. Each wallet account stores the same non-reversible fingerprint in user_data_128. Encode each of the three inputs in order as a signed big-endian 32-bit byte count followed by UTF-8 bytes. Use −1 for null and 0 for empty. Take the first 16 bytes of SHA-256 over that sequence. The engine cannot recover the strings or retain an arbitrary third string separately. Cash transfers use the same encoding.

## Phase 3 implementation

Wallet.deposit() reads cumulative Cash credits C and debits D together. It rejects a deposit of x units if C − D + x exceeds 10^34 − 1. It then attempts a single Hub Cash to wallet Cash posting. Its ID uses the first 124 SHA-256 bits over the concatenated 16-byte TigerBeetle encodings of the Cash account ID and C, followed by tag 7.

All concurrent deposits seeing C compete for one transfer ID. TigerBeetle accepts at most one. After a definitive ID conflict, the loser reads again and rechecks the ceiling. It retries only if C advanced. A withdrawal can only increase the available headroom. A withdrawal followed by another deposit never reuses an old ID because cumulative credits never decrease.

**Every Cash credit must follow this rule**, including liquidity releases. Direct external credits bypass it. Contended wallets may need several round trips. The public deposit API remains non-idempotent. An unknown outcome requires reconciliation before resubmission. A candidate ID alone cannot identify the winning caller when several callers propose the same deposit.

Wallet.withdraw() uses a fresh posted transfer ID and relies on the Cash debit restriction. Both operations use the posted transfer timestamp to read exact Cash history. The original amounts and balances use scale four. Receipt time preserves nanoseconds.

When the posting succeeds but the history read fails, catch exception.CashReceiptUnavailableException and call engine.recoverCashReceipt(walletId, exception.operationId()). This TigerBeetle-specific read verifies ledger, direction, code, flags and wallet before rebuilding the historical receipt. It never submits a transfer. An interruption during submission has an unknown outcome and is distinct from a confirmed posting.

## Phase 4 implementation

Wallet.allocate() posts one Cash debit and Liquidity credit with a fresh operation ID and the allocation metadata fingerprint. Wallet.release() reverses the direction with a new posting. Both receipts include the actual TigerBeetle transfer ID. Neither touches Hub Cash or Position.

Release checks posted Liquidity less pending debits. It excludes pending incoming credits. The precheck avoids spending a shared ID on a known failure. The Liquidity debit restriction enforces the rule again when the transfer executes, including races with new holds. A rejected debit raises InsufficientLiquidityException.

CashFunction.postCredit() coordinates deposits and releases. When Cash would exceed decimal(34,4), both deposit and release raise CashBalanceLimitExceededException directly. MySQL checks the limit under the wallet row lock and signals 30006. No transfer posts in either case.

TigerBeetle can remember a failed release ID after insufficient funds. Only an explicit [IdAlreadyFailed](https://docs.tigerbeetle.com/reference/requests/create_transfers/#id_already_failed) response lets a writer move to the next candidate at the same cumulative Cash credits. Append the positive failure count as four big-endian bytes to the hash input. All writers try the same sequence from zero. A successful competing credit requires rereading balances and restarting the sequence for the new total. Never advance the sequence on a timeout or an unknown outcome.

## Phase 5 implementation

Wallet.reserve() fingerprints the three metadata fields. LiquidityFunction.reserve() checks the wallets and amount and submits the two [payment legs](wallet.md) in one linked request. Each leg carries the same amount and fingerprint. The reservation reference identifies the pair through its derived IDs. No timeout or automatic cancellation is configured.

LiquidityFunction.commit() looks up both pending records by derived ID. It verifies the ledger, codes, pending flags, owner and role of each account, distinct wallets, matching amounts and metadata. This prevents a reservation from another ledger being committed through this engine. The lookup validates identity. The linked POST_PENDING_TRANSFER pair enforces single resolution atomically, using AMOUNT_MAX for each leg. The first commitment posts both legs. A subsequent call raises InvalidReservationException.

LiquidityFunction.submit() checks both results and reports the underlying rejection when the companion leg reports LinkedEventFailed. An interrupted write has an unknown outcome. Reconcile the derived pending and posting IDs before retrying. The reservation reference itself is never a transfer ID.

EngineOperationId carries BigInteger through allocation, release, reservation, commitment and invalid-reservation error reconstruction. Existing 64-bit MySQL IDs remain valid. Consumers must preserve integer precision when parsing JSON. MySQL rejects references outside its signed BIGINT range.

## Phase 6 comparison and concurrency tests

[WalletEngineParityTest](../src/test/java/org/mojave/core/wallet/engine/tigerbeetle/WalletEngineParityTest.java) runs the same scenarios through both WalletOperationEngine implementations. The MySQL dependency is test-scoped. Independent readers inspect committed MySQL rows and TigerBeetle accounts. The tests compare Cash, posted Liquidity, pending outgoing Liquidity and Position at quiescent checkpoints. They negate MySQL Position to use the public sign convention. Backend IDs and timestamps are engine-specific.

- Follow a payment from funding through reservation, commitment, release and withdrawal. Check receipts, rejection paths and exact balances.
- Reject self-transfers, nonpositive amounts, fractional units and out-of-range values before posting. Both engines use WalletAmount.normalize for decimal(34,4) validation.
- Fill Cash to its ceiling and verify that rejected deposits and releases leave funds unchanged.
- Race 64 one-unit requests against 16 units. Require 16 distinct accepted reservations and one successful commit per ID when each is submitted twice.
- Run three simultaneous payment streams A → B → C → A. Each sends 10.1234 per round. Verify distinct reservations, restored balances, zero outstanding holds and zero net positions. These are correctness checks. They do not establish a production throughput target.

## Wallet history

WalletBalanceQuery returns live balances at timestamp zero or a historical snapshot at the requested engine timestamp. PositionHistoryQuery reads recorded position changes. Committing a transfer records both wallets. The recovery worker retries unfinished transfer history writes using the reservation ID.

[TigerBeetleWalletModelTest](../src/test/java/org/mojave/core/wallet/engine/tigerbeetle/TigerBeetleWalletModelTest.java) checks live and historical reads through independent wallet references, receipt recovery, repeated cutoff capture and invalid transfers.

## Running the complete suite

Use Java 25, Maven, Python 3, MySQL 8.4, TigerBeetle 0.17.9 and nats-server. The [test runner](../src/test/python/run_wallet_tests.py) locates binaries on PATH or via MYSQLD, TIGERBEETLE, NATS_SERVER and MVN. It also checks ~/Tools/tigerbeetle/tigerbeetle. Run from the repository root.

```sh
python3 modules/core/wallet/engine/tigerbeetle/src/test/python/run_wallet_tests.py
```

The runner starts MySQL, TigerBeetle and NATS on loopback ports, runs the tests and stops all three before deleting the temporary directory. WalletNatsTest uses ledger 924 and dedicated wallet_nats schemas to verify the public APIs and recovery after injected database failures. It does not use the application database configuration. The default is 100 rounds per stream per engine. Set WALLET_TEST_ROUNDS=500 for 1,500 circular payments per engine. The comparison tests use ledger 920 and a dedicated wallet_test schema. The independent cutoff tests use ledger 945 and wallet_cutoff_test to check replay after restart and competing cutoff IDs. WalletHistoryTest uses separate wallet_history_engine_test and wallet_history_test schemas to test migration, rollback and replay.

## Running only the TigerBeetle tests

Run from the repository root with Java 25. Supply the optional property only for a **fresh disposable cluster** with cluster ID zero. The tests write fixtures on ledgers 901–919 and 921–923, plus 940–944, and expect ledger 104 to be empty. Without the property, replica-dependent tests are skipped.

```sh
mvn -f modules/pom.xml -pl :mojave-core-wallet-engine-tigerbeetle -am test \
    -Dtest=TigerBeetlePhaseOneTest,TigerBeetlePhaseTwoTest,TigerBeetlePhaseThreeTest,TigerBeetlePhaseFourTest,TigerBeetlePhaseFiveTest,TigerBeetleWalletModelTest -Dsurefire.failIfNoSpecifiedTests=false \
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

Look for `TigerBeetle load:` in Maven output. Throughput counts completed reserve and commit pairs per second. Latency covers both calls together. Each worker waits for its current transfer to finish before starting another. Provisioning, warmup and balance checks are excluded. The test checks each wallet's expected liquidity and position changes, zero cash and zero reservations after warmup and measurement. A failed call or balance mismatch fails the test.

Results describe a local single-replica engine workload with three shared wallets. They exclude network messaging through NATS, domain history writes and multi-replica consensus. Keep the workload and machine conditions consistent when comparing builds.
