# Daily settlement

The configured wallet engine owns balances, history and postings. The settlement domain owns the business date, participant roster, cutoff references, calculated amounts, external confirmation, posting progress and reconciliation. Keep those records durable across restarts.

## Close and calculate

These are conceptual steps for each ledger. The wallet module supplies cutoff markers, calculations, per-wallet postings, receipts and reconciliation over a supplied roster. The caller controls the window lifecycle and confirms that each payment is authorized. See the [shared API](implementation.md#phase-7-position-and-cutoff-api) and [MySQL implementation](../../mysql/history.md).

1. **OPEN.** Assign a unique cycle ID and identify its predecessor. Include all wallets with activity or outstanding balances, including wallets deactivated during the period.
2. **CLOSED.** Submit one zero-amount marker from HUB_CASH to HUB_SETTLEMENT with code 3003 and a stable ID for the ledger and cycle. Persist its TigerBeetle timestamp as Tn. On an uncertain outcome, retrieve and validate the original marker. A second marker would move the boundary. The integration suite verifies zero-amount support with TigerBeetle 0.17.9.
3. **CALCULATED.** For each wallet read posted Position at Tn and at Tprev, or reuse the verified previous snapshot. Persist the two balances and their difference. Reconcile the entire ledger before issuing instructions.
4. **SETTLED.** Require settlement confirmation, completion of the preceding cycle and successful reconciliation of every posting. Later cycles may be calculated while earlier cycles await confirmation.

For each [historical balance query](https://docs.tigerbeetle.com/reference/requests/get_account_balances/), select the Position account, both debit and credit directions, timestamp_max equal to the cutoff, reversed order and limit 1. Use only posted counters. If history is empty, verify the account identity, history flag and creation or activity history before accepting zero. A failed query or missing expected account is a reconciliation error. Establish a verified opening snapshot when migrating existing balances.

The interval is (Tprev, Tn]. Use the single marker timestamp for every wallet. Linked payment legs cannot straddle a separately submitted marker. A payment reserved before Tn and committed after it belongs to the next cycle. The cutoff is the marker's actual cluster time, which may differ from the scheduled wall-clock time.

```text
net        = position(Tn) − position(Tprev)
payable    = max(−net, 0)
receivable = max(net, 0)
```

The open position includes all unfinished cycles. Using it as the current cycle amount would count older unpaid obligations again. A zero net requires a recorded result and no settlement transfer.

## Post the offsets

| Wallet | Previous Position | Current Position | Payable | Receivable |
| --- | ---: | ---: | ---: | ---: |
| A | 0 | −400 | 400 | 0 |
| B | 0 | +250 | 0 | 250 |
| C | 0 | +150 | 0 | 150 |

Payables and receivables both total 400. Stop on any discrepancy. After confirmation post the following entries.

| Transfer code | Debit | Credit | Amount |
| ---: | --- | --- | ---: |
| 3001 | A.SETTLED_POSITION | HUB_SETTLEMENT | 400 |
| 3002 | HUB_SETTLEMENT | B.SETTLED_POSITION | 250 |
| 3002 | HUB_SETTLEMENT | C.SETTLED_POSITION | 150 |

Hub Settlement receives 400 in credits and 400 in debits. Each wallet's open position at the cutoff clears to zero if earlier cycles were settled. Position continues to accumulate. Cash, Liquidity and Hub Cash are untouched by these offsets. External cash movements require their own confirmed instructions.

If A sends another 50 after the cutoff, its live Position becomes −450. Posting the fixed +400 offset leaves −50 outstanding. Payments continue throughout calculation and posting.

## Overlapping cycles

This example follows the delayed settlement scenario in the PDF. A starts at zero.

| Event | Position | Settled Position | Open position | Cycle calculation |
| --- | ---: | ---: | ---: | --- |
| First cutoff | −400 | 0 | −400 | Pay 400 |
| Second cutoff | −300 | 0 | −300 | Receive 100 |
| New payment of 50 | −350 | 0 | −350 | Next cycle |
| First settlement | −350 | +400 | +50 | |
| Second settlement | −350 | +300 | −50 | |

The second cycle's receivable is −300 − (−400) = 100 even though the first cycle was unpaid at the second cutoff.

## Execute the wallet postings

Before the first payment, create an opening cutoff with zero unresolved exposure. For later windows use the previous closing marker. Calculate and retain the complete roster and amounts before posting. After the caller confirms settlement, execute the full net for each wallet.

```java
final var settlement = engine.settlement();
final var position = settlement.calculate(walletId, previous, current);

if (position.payable().signum() > 0) {
    settlement.settlePayable(walletId, previous, current, position.payable());
}

if (position.receivable().signum() > 0) {
    settlement.settleReceivable(walletId, previous, current, position.receivable());
}

final var result = settlement.reconcile(previous, current, walletIds);
```

The unit of atomicity is one wallet posting. The Hub may have an intermediate balance between postings. A zero-net wallet requires no instruction or receipt. The caller must supply distinct wallets from the intended settlement scope and enforce the business window sequence. The engine cannot infer roster completeness or external confirmation.

Each instruction checks the immutable window difference. The existing Settled Position must offset the opening Position, and a previously posted window for that wallet must end at or before the requested opening cutoff. This allows zero-activity gaps and delayed processing. A window with unresolved opening exposure or an overlapping prior posting is rejected. These checks cannot identify omitted windows whose combined exposure is zero. The caller must still enforce their sequence.

## Recovery and reconciliation

- Retry an uncertain instruction with identical arguments, or call lookupSettlement(walletId, current). Successful retries return the original operation ID, posting timestamp, action time and before/after offsets. SettlementNotFoundException indicates no posting was found.
- A different amount, direction or opening marker for an existing wallet and closing window raises SettlementConflictException. Never issue a new window ID to recover a lost response.
- A new instruction with the wrong amount or direction fails before posting. Partial amounts are unsupported. Release and withdrawal remain independent operations.
- Reconciliation verifies the identity, direction, amount and historical offsets for every found receipt. Missing postings produce an incomplete result. Inconsistent postings raise a conflict. Duplicate and empty rosters are rejected.
- Hub movement is the supplied wallets' posted receivables minus posted payables for this window. It excludes other windows. Equal movement alone cannot establish completeness. Both totals and the number of expected nonzero postings must match. A supplied subset that balances internally may still omit participants.
- A reconciliation read during execution can observe partial completion. Repeat it after all workers finish. The caller decides when to mark the business window complete.

## TigerBeetle ordering and retries

The financial transfer ID uses tag 9 and a SHA-256 prefix over ledger, wallet ID and closing window ID. The amount and direction are deliberately excluded. The 128-bit metadata field preserves the opening window ID in the low half and closing window ID in the high half. The 64-bit field preserves the wallet ID.

A zero-amount transfer with code 3004 goes from Settled Position to Hub Settlement immediately before the financial transfer in the same linked request. Its tag 10 ID uses the ledger, wallet ID and previous settlement posting timestamp (zero initially). Only one linked pair can extend the same observed wallet history. If a competing request wins, verify the stored financial transfer for the requested window. A different window claiming the same predecessor results in a conflict and requires a fresh check.

Receipt reconstruction uses the exact historical Settled Position balance after the financial transfer. Subsequent payments and settlement postings do not change that receipt. See the [MySQL equivalent](../../mysql/history.md#settlement-postings).
