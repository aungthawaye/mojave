package org.mojave.core.wallet.engine.tigerbeetle.operation;

import com.tigerbeetle.Client;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashBalanceLimitExceededException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CommittedTransfer;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientCashException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientLiquidityException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InvalidReservationException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.LiquidityOperations;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.engine.tigerbeetle.task.AllocateLiquidity;
import org.mojave.core.wallet.engine.tigerbeetle.task.CommitTransfer;
import org.mojave.core.wallet.engine.tigerbeetle.task.DepositCash;
import org.mojave.core.wallet.engine.tigerbeetle.task.ReleaseLiquidity;
import org.mojave.core.wallet.engine.tigerbeetle.task.ReserveTransfer;
import org.mojave.core.wallet.engine.tigerbeetle.task.WithdrawCash;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;

public final class LiquidityOperationsHandler implements LiquidityOperations {

    private final DepositCash depositCash;
    private final WithdrawCash withdrawCash;

    private final AllocateLiquidity allocateLiquidity;
    private final ReleaseLiquidity releaseLiquidity;

    private final ReserveTransfer reserveTransfer;
    private final CommitTransfer commitTransfer;

    public LiquidityOperationsHandler(final Client client, final int ledger) {

        this.depositCash = new DepositCash(client, ledger);
        this.withdrawCash = new WithdrawCash(client, ledger);
        this.allocateLiquidity = new AllocateLiquidity(client, ledger);
        this.releaseLiquidity = new ReleaseLiquidity(client, ledger);
        this.reserveTransfer = new ReserveTransfer(client, ledger);
        this.commitTransfer = new CommitTransfer(client, ledger);
    }

    @Override
    public CashReceipt deposit(final WalletId walletId, final BigDecimal amount,
                               final String userData1, final String userData2, final String userData3)
        throws WalletIdNotFoundException, CashBalanceLimitExceededException {

        return this.depositCash.execute(walletId, amount, userData1, userData2, userData3);
    }

    @Override
    public CashReceipt withdraw(final WalletId walletId, final BigDecimal amount,
                                final String userData1, final String userData2, final String userData3)
        throws WalletIdNotFoundException, InsufficientCashException {

        return this.withdrawCash.execute(walletId, amount, userData1, userData2, userData3);
    }

    @Override
    public WalletOperationId allocate(final WalletId walletId, final BigDecimal amount,
                                      final String userData1, final String userData2, final String userData3)
        throws WalletIdNotFoundException, InsufficientCashException {

        return this.allocateLiquidity.execute(walletId, amount, userData1, userData2, userData3);
    }

    @Override
    public WalletOperationId release(final WalletId walletId, final BigDecimal amount)
        throws WalletIdNotFoundException, InsufficientLiquidityException, CashBalanceLimitExceededException {

        return this.releaseLiquidity.execute(walletId, amount);
    }

    @Override
    public WalletOperationId reserve(final WalletId source, final WalletId destination, final BigDecimal amount,
                                     final String userData1, final String userData2, final String userData3)
        throws InsufficientLiquidityException, WalletIdNotFoundException {

        return this.reserveTransfer.execute(source, destination, amount, userData1, userData2, userData3);
    }

    @Override
    public CommittedTransfer lookupCommittedTransfer(final WalletOperationId reservationId)
        throws InvalidReservationException {

        return this.commitTransfer.lookup(reservationId);
    }

    @Override
    public void commit(final WalletOperationId reservationId) throws InvalidReservationException {

        this.commitTransfer.execute(reservationId);
    }
}
