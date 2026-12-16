# TigerBeetle wallet engine

The [wallet engine contract](../../../contract/src/main/java/org/mojave/core/wallet/contract/engine/WalletOperationEngine.java) uses Hub Cash and three accounts per wallet.

1. [Wallet accounts and payment flows](wallet.md) covers provisioning, posting directions, reservations and receipts.
2. [Implementation plan](implementation.md) covers Java components, storage decisions and compatibility.
3. [Running the complete suite](implementation.md#running-the-complete-suite) explains how to compare both wallet engines on disposable databases.
4. [TigerBeetle load test](implementation.md#tigerbeetle-load-test) measures concurrent reserve and commit throughput and latency.
5. [Position cutoffs](cutoff.md) describes the Wallet command and recovery.
6. [Wallet requestor performance](transfer-performance.md) compares both engines with 30 workers.

## How money moves

Deposits increase Cash. Allocation moves Cash into Liquidity. A reservation holds outgoing Liquidity. Commitment moves value to the receiver and records equal and opposite positions.

| Question | Source |
| --- | --- |
| How much can the wallet withdraw? | Posted Cash |
| How much can it send or release? | Posted Liquidity less outgoing reservations |
| How much has the wallet received net of payments? | Posted Position |
