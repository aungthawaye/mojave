# MySQL wallet history and settlement cutoffs

The [wallet engine contract](../../contract/src/main/java/org/mojave/core/wallet/contract/engine/WalletOperationEngine.java) exposes current balances, historical snapshots, cutoff creation and recovery, and per-wallet settlement calculations. This implementation uses the development migrations under [migration/wallet-engine/mysql](src/main/resources/all/migration/wallet-engine/mysql). Recreate an existing development schema from the updated scripts before using these features. Older balance rows cannot reconstruct historical payments.

## Writing history

Every balance mutation calls sp_record_wallet_history before committing. The helper runs inside the caller's transaction and assumes the affected wallet rows are already locked. It allocates a single mwe_wallet_event row and copies the resulting balances into mwe_wallet_history. Creation records zero balances. Reservation changes only the sender's reserved amount. Commitment records both wallets under one event number. A rollback removes the associated history.

Every future wallet writer must follow this protocol. Direct updates bypass the history. The wallet ID and event ID primary key supports a backward search for the latest version at or before a cutoff. History grows with wallet activity. Retain the opening versions required by outstanding and auditable windows.

## Why the gate is necessary

An auto-increment value alone cannot establish commit order. One transaction might allocate an earlier number and commit after the marker. Writers therefore take a shared lock on the same mwe_history_gate row before allocating their event number. Independent writers can hold that lock concurrently. The cutoff procedure takes an exclusive lock on that row, waits for earlier writers to finish and records a marker before releasing the lock. It never scans or locks all wallets. A writer still waiting to enter the history step belongs to the next window.

Only completed cutoff markers establish stable cross-wallet boundaries. Use the returned timestamp, an engine-local event ID, for historical queries. Use actionAt for display. Gaps in event IDs are valid. The settlement window ID is unique within the wallet database. Reusing a window ID returns its original marker. The caller must supply a distinct opening window ID for the initial baseline.

## Accounting convention

The stored Position increases for outgoing payments. Reads negate stored Position and Settled Position so the public convention matches TigerBeetle. A negative open position is payable. The [window calculation](../tigerbeetle/docs/settlement.md) uses closing Position less opening Position and ignores pending reservations.

## Settlement postings

The development schema adds mwe_settlement_posting and one mwe_hub_settlement row per wallet database. Recreate existing development databases from the updated migrations. Hub debits and credits are cumulative DECIMAL(65,4) counters. Per-window movement comes from the posted receipts.

sp_settle_payable and sp_settle_receivable each own a transaction. sp_validate_settlement locks the wallet first, checks the unique wallet and closing window key and validates the previous posting boundary. It recomputes the expected signed delta from the two history snapshots. A matching retry returns without changing balances. Error 30010 signals a settlement conflict.

sp_record_settlement updates only Settled Position and the wallet modification time, captures a history event, and records the receipt with the same event number and action time. Both procedures update the shared Hub row last, keeping its exclusive lock short. The entire instruction rolls back if any step fails. The journal uses the public receivable-positive convention, while the raw wallet and history columns use the existing MySQL payable-positive convention.

Receipt lookup uses the original posting row. See the [shared execution and reconciliation rules](../tigerbeetle/docs/settlement.md#execute-the-wallet-postings).
