package org.mojave.core.wallet.engine.tigerbeetle.task;

import com.tigerbeetle.Client;
import com.tigerbeetle.UInt128;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashBalanceLimitExceededException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientLiquidityException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.support.Amounts;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferCode;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;

public record ReleaseLiquidity(Client client, int ledger) {

    public WalletOperationId execute(final WalletId walletId, final BigDecimal amount)
        throws WalletIdNotFoundException, InsufficientLiquidityException, CashBalanceLimitExceededException {

        final var units = Amounts.toUnits(amount);
        final var transfer = new CashTransfer(this.client, this.ledger,
            AccountIds.liquidity(walletId, this.ledger), AccountIds.cash(walletId, this.ledger),
            units, TransferCode.RELEASE_LIQUIDITY, new byte[UInt128.SIZE]);

        return CashCredit.post(transfer).operation();
    }
}
