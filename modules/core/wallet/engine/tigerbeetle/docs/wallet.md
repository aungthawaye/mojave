# Wallet accounts and payment flows

## Provisioning

Configure one currency per engine instance because the current operations carry no currency parameter. Use one ledger per currency, for example MMK 104, USD 840 or SGD 702. Transfers stay within a ledger. Account codes identify roles, not currencies.

Create two shared Hub accounts per ledger and four accounts per wallet. Three wallets in one currency require 14 accounts. Enable [history](https://docs.tigerbeetle.com/reference/account/) on every account at creation so receipts and cutoff snapshots can be reconstructed.

| Account | Proposed code | Additional flag | Purpose |
| --- | ---: | --- | --- |
| HUB_CASH | 1001 | None | External deposits and withdrawals |
| HUB_SETTLEMENT | 1002 | None | Daily settlement counterparty |
| CASH | 2001 | DEBITS_MUST_NOT_EXCEED_CREDITS | Funds set aside for withdrawal or allocation |
| LIQUIDITY | 2002 | DEBITS_MUST_NOT_EXCEED_CREDITS | Spendable funds |
| POSITION | 2003 | None | Cumulative committed payments |
| SETTLED_POSITION | 2004 | None | Cumulative settlement offsets, called PosSettled in the PDF |

At startup, verify existing Hub IDs, codes, ledger and flags. Create missing accounts and verify again after a concurrent creation. Fail startup on conflicting definitions. Never recreate a live account to change its flags.

For account().create(), submit Cash, Liquidity, Position and Settled Position in one [linked chain](https://docs.tigerbeetle.com/coding/linked-events/). Set LINKED on the first three entries only. All four begin at zero. Return the final creation timestamp as the engine reference. A repeated public create raises DuplicateWalletIdException. Treat a partial or incompatible account set as an integrity error.

## Balance calculations

Use posted counters for business balances. Only outgoing pending Liquidity reduces spending capacity.

```text
cash               = CASH.credits_posted − CASH.debits_posted
liquidity          = LIQUIDITY.credits_posted − LIQUIDITY.debits_posted
reserved           = LIQUIDITY.debits_pending
available          = liquidity − reserved
position           = POSITION.debits_posted − POSITION.credits_posted
settled_position   = SETTLED_POSITION.debits_posted − SETTLED_POSITION.credits_posted
open_position      = position + settled_position
```

Negative open position means the wallet owes the Hub. Positive means the Hub owes the wallet. MySQL's sp_commit_transfer increments the sender's position and decrements the receiver's. Negate the TigerBeetle position when comparing with that MySQL convention. Document one public sign convention before introducing position queries.

## Posting journal

Each row represents a transfer for the full operation amount. Codes below are proposed transfer codes, independent of account codes.

| Operation | Code | Debit | Credit | Result |
| --- | ---: | --- | --- | --- |
| Deposit | 1001 | HUB_CASH | A.CASH | CashReceipt |
| Withdraw | 1002 | A.CASH | HUB_CASH | CashReceipt |
| Allocate | 1003 | A.CASH | A.LIQUIDITY | WalletOperationId |
| Release | 1004 | A.LIQUIDITY | A.CASH | WalletOperationId |
| Payment send | 2001 | A.LIQUIDITY | A.POSITION | First pending leg |
| Payment receive | 2002 | B.POSITION | B.LIQUIDITY | Second pending leg |

Deposit and withdrawal record confirmed external cash movement. Allocation and release move value within the wallet. Let TigerBeetle enforce the debit restrictions in the write itself. A preliminary Java balance lookup cannot protect against a competing debit.

For CashReceipt, retain the transfer ID and assigned timestamp. Read the Cash history entry at that exact timestamp with both debit and credit directions enabled. Current balance is the resulting posted Cash. Previous balance is current minus amount for deposits and current plus amount for withdrawals. Convert the cluster timestamp to Instant without losing nanoseconds. If history retrieval fails, recover the receipt by transfer ID before considering another write.

## Two-phase payment

1. **Reserve.** Validate distinct wallets and a positive representable amount. Generate one reservation ID and derive the two pending IDs. Submit the send with PENDING and LINKED, then the receive with PENDING. Return the reservation ID only when both succeed. Use no automatic expiry initially. Track unresolved holds operationally.
2. **Commit.** Resolve both pending IDs with fresh resolution IDs in a single linked pair of POST_PENDING_TRANSFER events. Post the full reserved amount on both sides. Verify the original pair belongs to the expected payment roles. The server resolves each hold at most once. An unknown or already committed reservation on a new call raises InvalidReservationException, matching MySQL.
3. **Future cancellation.** Link two VOID_PENDING_TRANSFER events to release an unresolved pair. Cancellation is absent from the current contract. A completed payment would require a separate compensating business operation.

See [TigerBeetle two-phase transfers](https://docs.tigerbeetle.com/coding/two-phase-transfers/). Pending incoming credits provide no spending power. Pending Position entries never enter settlement calculations.

## Worked payment

A deposits 1,000, withdraws 200, allocates 600 and releases 100. A now has 300 Cash and 500 Liquidity. B starts with 200 Cash and 400 Liquidity. A sends B 150.

| Stage | Wallet | Cash | Liquidity | Reserved | Available | Position |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| Before | A | 300 | 500 | 0 | 500 | 0 |
| Before | B | 200 | 400 | 0 | 400 | 0 |
| Reserved | A | 300 | 500 | 150 | 350 | 0 |
| Reserved | B | 200 | 400 | 0 | 400 | 0 |
| Committed | A | 300 | 350 | 0 | 350 | −150 |
| Committed | B | 200 | 550 | 0 | 550 | +150 |

Total posted Liquidity stays at 900. Both Hub accounts and both Settled Position accounts remain unchanged. At commitment B may spend the incoming 150 immediately.

## Withdrawal eligibility

The [MySQL procedures](../../mysql/src/main/resources/all/migration/wallet-engine/mysql/) and the PDF's base model permit release up to available Liquidity. B could release the new 150 and withdraw it before settlement. A settled-only policy would require a second eligibility constraint enforced atomically with release. The six accounts alone do not implement that additional rule.
