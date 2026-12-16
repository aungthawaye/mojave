package org.mojave.core.wallet.engine.tigerbeetle.operation;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashBalanceLimitExceededException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CommittedTransfer;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientCashException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientLiquidityException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InvalidReservationException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.LiquidityOperations;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.ReservedTransfer;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.functions.LiquidityFunction.LiquidityReceipt;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.functions.LiquidityFunction.CommitmentReceipt;
import java.math.BigDecimal;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.Ledger;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.transfer.TransferIds;

public final class LiquidityOperationsHandler implements LiquidityOperations {

    private final Ledger ledger;

    public LiquidityOperationsHandler(final Ledger ledger) {

        this.ledger = ledger;
    }

    @Override
    public CashReceipt deposit(final WalletId walletId, final BigDecimal amount,
                               final String userData1, final String userData2, final String userData3)
        throws WalletIdNotFoundException, CashBalanceLimitExceededException {

        final var receipt = this.ledger.wallet(walletId).deposit(amount, userData1, userData2, userData3);

        return new CashReceipt(receipt.operationId(), receipt.previousBalance(),
            receipt.currentBalance(), receipt.actionAt());
    }

    @Override
    public CashReceipt withdraw(final WalletId walletId, final BigDecimal amount,
                                final String userData1, final String userData2, final String userData3)
        throws WalletIdNotFoundException, InsufficientCashException {

        final var receipt = this.ledger.wallet(walletId).withdraw(amount, userData1, userData2, userData3);

        return new CashReceipt(receipt.operationId(), receipt.previousBalance(),
            receipt.currentBalance(), receipt.actionAt());
    }

    @Override
    public WalletOperationId allocate(final WalletId walletId, final BigDecimal amount,
                                      final String userData1, final String userData2, final String userData3)
        throws WalletIdNotFoundException, InsufficientCashException {

        final var receipt = this.allocateWithReceipt(walletId, amount, userData1, userData2, userData3);

        return receipt.operationId();
    }

    public LiquidityReceipt allocateWithReceipt(final WalletId walletId, final BigDecimal amount,
                                                 final String userData1, final String userData2, final String userData3)
        throws WalletIdNotFoundException, InsufficientCashException {

        return this.ledger.wallet(walletId).allocate(amount, userData1, userData2, userData3);
    }

    @Override
    public WalletOperationId release(final WalletId walletId, final BigDecimal amount)
        throws WalletIdNotFoundException, InsufficientLiquidityException, CashBalanceLimitExceededException {

        final var receipt = this.releaseWithReceipt(walletId, amount);

        return receipt.operationId();
    }

    public LiquidityReceipt releaseWithReceipt(final WalletId walletId, final BigDecimal amount)
        throws WalletIdNotFoundException, InsufficientLiquidityException, CashBalanceLimitExceededException {

        return this.ledger.wallet(walletId).release(amount);
    }

    @Override
    public WalletOperationId newReservationId() {

        return TransferIds.newReservation();
    }

    @Override
    public void reserve(final ReservedTransfer reservation, final String userData1,
                        final String userData2, final String userData3)
        throws InsufficientLiquidityException, WalletIdNotFoundException {

        final var sender = this.ledger.wallet(reservation.source());
        final var receiver = this.ledger.wallet(reservation.destination());

        sender.reserve(reservation.reservationId(), receiver, reservation.amount(), userData1, userData2, userData3);
    }

    @Override
    public CommittedTransfer commitReserved(final ReservedTransfer reservation) throws InvalidReservationException {

        return committedTransfer(this.ledger.commitReserved(reservation));
    }

    @Override
    public CommittedTransfer lookupCommittedTransfer(final WalletOperationId reservationId)
        throws InvalidReservationException {

        return committedTransfer(this.ledger.lookupCommittedTransfer(reservationId));
    }

    @Override
    public CommittedTransfer commit(final WalletOperationId reservationId) throws InvalidReservationException {

        return committedTransfer(this.ledger.commit(reservationId));
    }

    private static CommittedTransfer committedTransfer(final CommitmentReceipt receipt) {

        return new CommittedTransfer(receipt.reservationId(), receipt.sourceWalletId(),
            receipt.destinationWalletId(), receipt.amount(), receipt.actionAt());
    }
}
