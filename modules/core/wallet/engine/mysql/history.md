# MySQL wallet history

The engine supports live balances and historical snapshots. Recreate the development schema from the [engine migrations](src/main/resources/all/migration/wallet-engine/mysql) before using the updated procedures.

## Writing history

Every balance mutation calls sp_record_wallet_history before committing. The helper runs inside the caller's transaction and assumes the affected wallet rows are already locked. It allocates a single mwe_wallet_event row and copies the resulting balances into mwe_wallet_history. Creation records zero balances. Reservation changes only the sender's reserved amount. Commitment records both wallets under one event number. A rollback removes the associated history.

Read the latest version at or before the requested event ID for each wallet. Event IDs alone do not guarantee commit order across independent wallets.
## Accounting convention
MySQL stores outgoing transfers as positive Position changes. The public balance reverses that sign so incoming transfers increase Position.

## Position cutoffs

`sp_cutoff_positions` locks the engine's singleton `mwe_position_cutoff_cursor` row and checks for an existing receipt. A replay leaves the cursor unchanged. For a new ID, one INSERT SELECT at READ COMMITTED isolation joins the current wallet positions to the preceding cutoff's closing values. Generated columns store payable and receivable amounts.

The procedure checks the totals and previous wallet membership before advancing the cursor. It commits the header, details and cursor together. The microsecond timestamp records capture time. The stored rows define the exact boundary because history events can commit out of order. The left join in the result includes the header even for an empty window.

The development engine schema uses updated initialization scripts. Recreate only disposable development schemas. Preserve the engine's receipt history when planning any migration of existing data.

See the [Wallet cutoff flow](../tigerbeetle/docs/cutoff.md) for replay and domain history.
