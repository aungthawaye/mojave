package org.mojave.core.wallet.engine.tigerbeetle.task;

import com.tigerbeetle.Client;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashBalanceLimitExceededException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientLiquidityException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.support.Amounts;
import org.mojave.core.wallet.engine.tigerbeetle.support.UserData;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferCode;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;

public record DepositCash(Client client, int ledger) {

    public CashReceipt execute(final WalletId walletId, final BigDecimal amount,
                               final String userData1, final String userData2, final String userData3)
        throws WalletIdNotFoundException, CashBalanceLimitExceededException {

        final var units = Amounts.toUnits(amount);
        final var cash = AccountIds.cash(walletId, this.ledger);
        final var transfer = new CashTransfer(this.client, this.ledger,
            AccountIds.hubCash(this.ledger), cash, units, TransferCode.DEPOSIT_CASH,
            UserData.fingerprint(userData1, userData2, userData3));

        try {

            final var posted = CashCredit.post(transfer);

            return transfer.receipt(posted.operation(), posted.timestamp());
        } catch (final InsufficientLiquidityException exception) {
            throw new IllegalStateException("Unexpected debit restriction on Hub Cash.", exception);
        }
    }
}
