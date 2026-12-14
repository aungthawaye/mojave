# TigerBeetle wallet engine

This is the implementation of [WalletOperationEngine](../../../contract/src/main/java/org/mojave/core/wallet/contract/engine/WalletOperationEngine.java). It follows the Cash, Liquidity, Position and PosSettled model in *Settlement_Design.pdf* (sections 3–9). Mojave separates the PDF's switch counterparty into Hub Cash and Hub Settlement. This design supersedes the older Balance and Capacity model in the module README.

1. [Wallet accounts and payment flows](wallet.md) covers provisioning, posting directions, reservations and receipts.
2. [Daily settlement](settlement.md) covers concurrent payments, cycle calculation, settlement offsets and recovery.
3. [Implementation plan](implementation.md) covers Java components, storage decisions and compatibility.
4. [Running the complete suite](implementation.md#running-the-complete-suite) explains how to compare both wallet engines on disposable databases.
5. [TigerBeetle load test](implementation.md#tigerbeetle-load-test) measures concurrent reserve and commit throughput and latency.

## How money moves

A deposit increases Cash. Allocation moves Cash into spendable Liquidity. A reservation holds outgoing Liquidity. Commitment moves value to the receiver and records equal and opposite positions. The receiver can spend the funds immediately. Daily settlement offsets the obligations already recorded by payments. Release and withdrawal are separate instructions.

| Question | Source |
| --- | --- |
| How much can the wallet withdraw? | Posted Cash |
| How much can it send or release? | Posted Liquidity less outgoing reservations |
| What did it owe or earn during one cycle? | Change in posted Position between two cutoffs |
| What remains outstanding across all cycles? | Posted Position plus posted Settled Position |
| Which cycles have completed? | Settlement domain records reconciled against TigerBeetle |

Both wallet engines support [historical snapshots and settlement cutoff calculations](implementation.md#phase-7-position-and-cutoff-api). Both also support [per-wallet settlement execution and recovery](settlement.md#execute-the-wallet-postings). The base release rule allows unsettled receipts to become withdrawable. Review that policy before enabling production withdrawals.
