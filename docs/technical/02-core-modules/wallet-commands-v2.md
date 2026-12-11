# Wallet commands v2

> Historical design: the command execution layer has been removed while the wallet module is being reimplemented. The APIs and tests described below are no longer available.

The default command surface uses `WalletOperationEngine.commands()`. Commands describe complete
funding, transfer and reservation operations. The former single-wallet balance/position/NDC
commands, their handlers/transports, and WalletEngine/MySqlWalletEngine have been removed.
Only the current versioned command surface is registered. Historical Flyway migrations remain
unchanged for existing databases; they do not enable the removed runtime implementation.

## Commands

All mutations carry a positive, caller-persisted `commandId`. Allocate it once before remote IO.
IDs are JSON strings. Business `transactionId` is correlation data, not the v2 idempotency key;
one business transaction can legitimately issue several distinct commands.

| Command | Inputs in addition to commandId | Receipt |
| --- | --- | --- |
| CreateWallet | owner, currency, tag, name | walletId |
| TerminateWallet | walletId, currency, reason | walletId |
| DepositFunds / WithdrawFunds | walletId, currency, transactionId, amount, transactionAt, description | transferId |
| TransferFunds | sourceWalletId, destinationWalletId, currency, transactionId, amount, transactionAt, description | transferId |
| ReserveTransfer | same immutable details as TransferFunds | reservationId |
| CommitTransfer | reservationId | reservationId, transferId |
| ReleaseTransfer | reservationId, reason | reservationId, resolutionId |
| IncreaseCapacity / DecreaseCapacity | walletId, currency, transactionId, positive amount, transactionAt, description | transferId |
| ReverseWithdrawal | originalWithdrawalId, reason | originalWithdrawalId, transferId |

All receipts also contain commandId. Transfer and reservation IDs are opaque; callers must not
extract currency, timestamps or wallet IDs from their representation. Currency scale is enforced
without rounding. Equivalent decimal scales normalize to the same command payload. Zero and
negative public amounts are rejected. Both wallets must differ and use the supplied currency.

HTTP mutations are `POST /wallet/v2/<kebab-case-command-name>`, for example
`/wallet/v2/reserve-transfer`. NATS subjects are
`sub-wallet.v2.<kebab-case-command-name>-command`. Asynchronous commitment uses
`tp-wallet.v2.commit-transfer-command`, with an explicit-ack durable consumer.

## Reservation and money semantics

Reservations have one immutable source, destination, amount and currency. Only PENDING can become
COMMITTED or RELEASED. A successful retry of the *same command* returns its original receipt;
a new command attempting to resolve an already resolved reservation reports its terminal state.
Commit and release race atomically; only one wins. Neither partial commit nor automatic expiration
is offered by this common contract.

Deposit records confirmed external funds; withdrawal records confirmed external funds leaving.
Neither invokes a bank or changes capacity or position. Capacity changes remain separate operations.
Transfer and commitment change both wallet balances and equal-and-opposite business positions.
Pending incoming funds are not spendable. Release changes no posted balance.

Outgoing transfer/reservation checks are:

- amount <= posted balance - pending outgoing
- position + pending outgoing + amount <= capacity

Capacity reductions must stay nonnegative and cover posted position plus pending outgoing.
Capacity increases must fit posted balance. Withdrawals must leave sufficient balance for both
capacity and pending outgoing. Ordinary transfers can leave posted balance below capacity.

Withdrawal reversal loads the original withdrawal and posts a new compensation. It does not modify
history or capacity/position. A unique original-withdrawal claim prevents a second compensation,
including concurrent commands with different IDs. The original withdrawal must exist; a deposit or
ordinary transfer cannot be reversed through this command.

Normal termination rejects pending outgoing **or incoming** reservations atomically. It closes the
accounts while retaining balances and history. It does not require zero posted balance, sweep funds,
or implement emergency freezing. Resolve reservations before closure.

## Retry and recovery

Handlers validate the request and call the engine directly. There is no domain command journal
or command-status query. Callers retain the original command ID and payload for retries.

MySQL stores `mwo_command` receipt and fingerprint atomically with the financial changes, under a
request lock acquired before the currency clock. Each named `sp_mwc_*` procedure owns its transaction,
rollback handler and receipt. Helpers never commit. Calls use an independent autocommit connection.
The existing per-currency write serialization remains; this work does not change its throughput model.

TigerBeetle uses the stable command identity for the primary transfer and deterministic companion
IDs. The primary fingerprint and resolution reference are checked before/after submission. Its
existence proves the entire linked chain succeeded. TigerBeetle stores the fingerprint, not the
full descriptive request metadata; callers must retain that metadata when needed for reconciliation.
Low-level methods retain their existing API and retry limitations; new callers must use `commands()`.

Recover uncertain outcomes by resubmitting the original request. Do not replace an uncertain command with a fresh ID. After a definite rejection,
a deliberate new business attempt should use a new ID. Transport failures use OUTCOME_UNKNOWN;
HTTP returns 503. MySQL deadlock/lock-timeout rollbacks return ENGINE_BUSY (also 503),
distinct from an uncertain connection failure. Both can be retried with the original identity. Business conflicts return stable codes and HTTP 409. JetStream redelivers unknown
outcomes using the original payload; terminal business rejections terminate delivery and are logged.
Operations must monitor these terminal failures and reconcile uncertain outcomes against engine records.

No arbitrary application timestamp is presented as an engine commit timestamp. `transactionAt` is
business metadata. Historical position cutoffs remain on `position().getAll(...)`, with the engine's
existing inclusive timestamp semantics.

## Provisioning and deployment

CreateWallet commits PROVISIONING metadata with a stable wallet ID, idempotently creates engine
accounts, then marks ACTIVE. Recovery can resume after either transaction or engine creation.
The natural key remains owner/currency/tag; conflicting names or a closed wallet are rejected.
Termination updates metadata only after engine closure. Engine state remains authoritative for
financial operations even if metadata completion is temporarily delayed.

Production wallet replier/consumer and mono dependencies now construct MySqlWalletOperationEngine.
TigerBeetle can be supplied as the WalletOperationEngine bean by deployment configuration.

Apply additive domain, engine and FSPIOP migrations before switching writers. Existing migration
files were not rewritten. Existing legacy wallet metadata is marked LEGACY and CreateWallet refuses
to silently provision an empty replacement. Legacy balances, pending reservations and positions are
**not** automatically copied into the new engine. Reconcile and explicitly migrate opening state,
then mark the corresponding metadata ACTIVE as part of the controlled cutover. Never mix legacy
`mwe_*` writers with `mwo_*` writers for the same logical balances.

TigerBeetle adds RESERVATION_GUARD accounts (ledger prefix 0x07000000), carrying the negative count
of unresolved reservations on both wallets. Reserve increments obligations; commit/release removes
them in the same linked chain. Closure checks this guard in its linked chain. Existing TigerBeetle
wallets require an offline, reconciled backfill of these accounts and their shared control accounts
before using this code. The previous FUNDING_GUARD backfill requirement still applies. Do not run
old binaries that omit either mirror against wallets served by this version.

FSPIOP resolves source and destination wallets using the same scenario at reservation time.
`tf_wallet_command` persists separate RESERVE, COMMIT and RELEASE identities per business transaction
before remote calls. Rail contracts and persistence use the shared ReservationId type directly. An additive migration
widens the existing reservation_id column to DECIMAL(39,0), preserving historical values and full
unsigned-128-bit references. Unused payer/payee commitment and rollback fields are no longer mapped;
their historical database columns remain intact. No recipient is supplied or changed at commitment time.

## Verification

Tests opt in to disposable services and never require production endpoints:

- `WalletCommandContractTest`: exact amounts, fingerprints, JSON ID precision.
- `MySqlWalletCommandsIT` and `TigerBeetleWalletCommandsIT`: duplicate/concurrent replay, conflicts,
  reservation resolution races, capacity/funding rules, closure, and unique withdrawal reversal.
- `WalletCommandRecoveryIT`: engine success followed by lost domain completion, provisioning recovery,
  durable original metadata and conflicting requests.
- `TigerBeetleWalletOperationEngineFullTest`: existing operation regression suite and concurrent
  transfer/reserve/commit position conservation.
- `WalletCommandReplierIT` and `CommitTransferConsumerIT`: NATS receipts/errors and redelivery of an
  uncertain command.

Integration properties: `wallet.command.integration=true`, `wallet.command.nats.integration=true`.
Defaults are disposable MySQL on 33317/database wallet_commands, TigerBeetle on 33417/cluster 0,
and NATS on 34217. Existing TigerBeetle regression tests accept `tigerbeetle.address`.
