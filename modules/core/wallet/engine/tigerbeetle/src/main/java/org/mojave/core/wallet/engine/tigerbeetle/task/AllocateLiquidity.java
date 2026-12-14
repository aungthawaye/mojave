package org.mojave.core.wallet.engine.tigerbeetle.task;

import com.tigerbeetle.Client;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientCashException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.support.Amounts;
import org.mojave.core.wallet.engine.tigerbeetle.support.UserData;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferCode;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferIds;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;

public record AllocateLiquidity(Client client, int ledger) {

    public WalletOperationId execute(final WalletId walletId, final BigDecimal amount,
                                     final String userData1, final String userData2, final String userData3)
        throws WalletIdNotFoundException, InsufficientCashException {

        final var units = Amounts.toUnits(amount);
        final var operation = TransferIds.newOperation();
        final var transfer = new CashTransfer(this.client, this.ledger,
            AccountIds.cash(walletId, this.ledger), AccountIds.liquidity(walletId, this.ledger),
            units, TransferCode.ALLOCATE_LIQUIDITY, UserData.fingerprint(userData1, userData2, userData3));

        final var result = transfer.post(operation);

        return switch (result.status()) {
            case Created -> operation;
            case DebitAccountNotFound -> throw new WalletIdNotFoundException();
            case ExceedsCredits -> throw new InsufficientCashException();
            default -> throw new IllegalStateException("Liquidity allocation failed with " + result.status());
        };
    }
}
