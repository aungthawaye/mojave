package org.mojave.core.wallet.contract.engine;

import org.mojave.core.wallet.contract.engine.SettlementJournal.Posting;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.PositionOperations;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementAmountMismatchException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementConflictException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoffNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementDirection;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementDirectionMismatchException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementOperations;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementPosition;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReconciliation;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;
import java.util.Collection;

public abstract class WindowSettlementOperations implements SettlementOperations {

    private final PositionOperations positions;
    private final SettlementJournal journal;

    protected WindowSettlementOperations(final PositionOperations positions, final SettlementJournal journal) {

        this.positions = positions;
        this.journal = journal;
    }

    private SettlementWindowRange range(final SettlementWindowId previous, final SettlementWindowId current)
        throws SettlementCutoffNotFoundException {

        return new SettlementWindowRange(this.lookupCutoff(previous), this.lookupCutoff(current));
    }

    @Override
    public final SettlementPosition calculate(final WalletId walletId, final SettlementWindowId previousWindowId,
                                              final SettlementWindowId currentWindowId)
        throws WalletIdNotFoundException, SettlementCutoffNotFoundException {

        return this.range(previousWindowId, currentWindowId).calculate(this.positions, walletId);
    }

    @Override
    public final SettlementReceipt settlePayable(final WalletId walletId, final SettlementWindowId previous,
                                                  final SettlementWindowId current, final BigDecimal amount)
        throws WalletIdNotFoundException, SettlementCutoffNotFoundException, SettlementAmountMismatchException,
               SettlementDirectionMismatchException, SettlementConflictException {

        return this.settle(walletId, previous, current, amount, SettlementDirection.PAYABLE);
    }

    @Override
    public final SettlementReceipt settleReceivable(final WalletId walletId, final SettlementWindowId previous,
                                                     final SettlementWindowId current, final BigDecimal amount)
        throws WalletIdNotFoundException, SettlementCutoffNotFoundException, SettlementAmountMismatchException,
               SettlementDirectionMismatchException, SettlementConflictException {

        return this.settle(walletId, previous, current, amount, SettlementDirection.RECEIVABLE);
    }

    private SettlementReceipt settle(final WalletId walletId, final SettlementWindowId previous,
                                     final SettlementWindowId current, final BigDecimal amount,
                                     final SettlementDirection direction)
        throws WalletIdNotFoundException, SettlementCutoffNotFoundException, SettlementAmountMismatchException,
               SettlementDirectionMismatchException, SettlementConflictException {

        final var normalized = WalletAmount.normalize(amount);
        final var existing = this.journal.find(walletId, current);

        if (existing.isPresent()) {
            return SettlementWindowRange.verify(existing.get(), walletId, previous, current, direction, normalized);
        }

        final var range = this.range(previous, current);
        final var position = range.calculate(this.positions, walletId);
        final var net = position.netPosition();

        if (net.signum() == 0 || (net.signum() < 0) != (direction == SettlementDirection.PAYABLE)) {
            throw new SettlementDirectionMismatchException(direction, net);
        }

        if (normalized.compareTo(net.abs()) != 0) {
            throw new SettlementAmountMismatchException(net.abs(), normalized);
        }

        this.journal.post(new Posting(walletId, range.previous(), range.current(),
            direction, normalized, position.openingPosition()));

        final var receipt = this.journal.find(walletId, current)
            .orElseThrow(() -> new IllegalStateException("Missing posted settlement for wallet " + walletId));

        return SettlementWindowRange.verify(receipt, walletId, previous, current, direction, normalized);
    }

    @Override
    public final SettlementReceipt lookupSettlement(final WalletId walletId, final SettlementWindowId current)
        throws SettlementNotFoundException, SettlementConflictException {

        return this.journal.find(walletId, current)
            .orElseThrow(() -> new SettlementNotFoundException(walletId, current));
    }

    @Override
    public final SettlementReconciliation reconcile(final SettlementWindowId previous, final SettlementWindowId current,
                                                     final Collection<WalletId> walletIds)
        throws WalletIdNotFoundException, SettlementCutoffNotFoundException, SettlementConflictException {

        return this.range(previous, current).reconcile(this.positions, this.journal, walletIds);
    }
}
