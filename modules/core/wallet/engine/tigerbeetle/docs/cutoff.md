# Position cutoffs

Call `engine.position().cutoff(cutoffId)` to close a window or replay the original receipt. The engine owns ordering, idempotency and all financial calculations. This call works independently of the Wallet domain database.

The receipt includes the requested ID, previous ID, engine timestamp, cutoff time, totals and one entry per wallet ordered by wallet ID. Entries include opening and closing posted positions, payable and receivable. The first window and newly created wallets open at zero. A hold contributes only once it commits.

Subtract opening from closing. A positive change is receivable and the absolute value of a negative change is payable. A wallet moving from +100 to +60 owes 40 for this window. Total payable must equal total receivable. No balances change when the window closes.

## Ordering and retries

- [MySQL](../../mysql/history.md) orders cutoffs within the engine transaction and stores the complete receipt for replay.
- TigerBeetle creates a deterministic marker account with code 3001 for each ledger and cutoff ID. The marker's creation timestamp closes the window. The immediately preceding marker on that ledger defines the opening boundary. Numeric ID order and client response order have no effect.
- TigerBeetle enumerates Position accounts existing at the closing boundary. For each account, it reads posted balances at both boundaries unless the account was created during this window. History reads are bounded to 16 workers. Preserve account history and markers for replay.
- Once a marker exists, its boundary survives interruption. Retry the same ID to reconstruct the original receipt. A later cutoff uses that marker even if its caller never received the result.

## Wallet history

Send `CutoffPositionsCommand.Input` with a positive `CutoffId` to `sub-wallet.cutoff-positions-command`. The handler calls the engine and then records the window and its details in one domain transaction. The response contains the same ID and each wallet's payable and receivable amounts.

If history persistence fails, retry the original ID. The next cutoff can proceed independently. The domain accepts an engine predecessor reference before that earlier window has been recorded. Replaying a matching receipt is safe. Conflicting history is rejected. There is no automatic backfill of failed writes.

The command returns all wallets in one reply. Check the NATS payload limit and timeout when sizing deployments.

## Upgrading a development environment

The domain migration `V1_9__engine_owned_cutoffs.sql` drops the old cursor and the foreign key between consecutive windows. It keeps the recorded windows, details and unique predecessor constraint. Check any outstanding ID in the old cursor before upgrading and retain it for replay. The MySQL engine's development schema has changed separately. Keep matching engine and domain history together when restoring data.
