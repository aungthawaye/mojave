# Wallet module

Wallet commands express complete external funding, wallet-to-wallet transfers, reservations,
capacity changes and account lifecycle operations. Both MySQL and TigerBeetle implement the paired
operation model through `WalletOperationEngine`.

The public command contracts live in `org.mojave.core.wallet.contract.command.v2`:

- CreateWallet and TerminateWallet manage recoverable provisioning and closure.
- DepositFunds and WithdrawFunds record external funds; ReverseWithdrawal posts a unique compensation.
- TransferFunds posts both wallets atomically.
- ReserveTransfer fixes both wallets, currency and amount; CommitTransfer posts the reservation,
  while ReleaseTransfer releases it without changing posted balances.
- IncreaseCapacity and DecreaseCapacity adjust the outgoing allowance independently of funding.

Every mutation has a durable command ID. The domain journal retains original intent and responses;
engine-side deduplication covers crashes after engine success but before domain completion.

The previous single-wallet balance/position/NDC command implementation has been removed. Existing
Flyway history remains unchanged, and legacy wallet state requires explicit reconciliation and
migration before cutover.

See [Wallet commands v2](wallet-commands-v2.md) for contracts, invariants, retry behavior, wire
subjects, provisioning, migrations, backend differences and validation.
