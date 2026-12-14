package org.mojave.core.wallet.contract.engine;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine.PositionOperations;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementConflictException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoff;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementDirection;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementPosition;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReconciliation;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.scheme.rule.constant.CurrencyDecimal;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Set;

record SettlementWindowRange(SettlementCutoff previous, SettlementCutoff current) {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(CurrencyDecimal.SCALE);

    SettlementWindowRange {

        if (previous.timestamp() >= current.timestamp()) {
            throw new IllegalArgumentException("Settlement cutoffs must be strictly increasing.");
        }
    }

    SettlementPosition calculate(final PositionOperations positions, final WalletId walletId)
        throws WalletIdNotFoundException {

        final var opening = positions.positionAt(walletId, this.previous.timestamp());
        final var closing = positions.positionAt(walletId, this.current.timestamp());

        return new SettlementPosition(walletId, this.current.settlementWindowId(), opening, closing);
    }

    SettlementReconciliation reconcile(final PositionOperations positions, final SettlementJournal journal,
                                       final Collection<WalletId> walletIds)
        throws WalletIdNotFoundException, SettlementConflictException {

        final var wallets = Set.copyOf(walletIds);

        if (wallets.isEmpty() || wallets.size() != walletIds.size()) {
            throw new IllegalArgumentException("Supply a nonempty set of distinct wallet IDs.");
        }

        var payable = ZERO;
        var receivable = ZERO;
        var paid = ZERO;
        var received = ZERO;
        var expected = 0;
        var completed = 0;

        for (final var wallet : wallets) {

            final var position = this.calculate(positions, wallet);
            final var net = position.netPosition();

            payable = payable.add(position.payable());
            receivable = receivable.add(position.receivable());

            if (net.signum() != 0) {
                expected++;
            }

            final var posting = journal.find(wallet, this.current.settlementWindowId());

            if (posting.isEmpty()) {
                continue;
            }

            final var direction = net.signum() < 0 ? SettlementDirection.PAYABLE : SettlementDirection.RECEIVABLE;
            final var receipt = verify(posting.get(), wallet, this.previous.settlementWindowId(),
                this.current.settlementWindowId(), direction, net.abs());

            if (receipt.timestamp() <= this.current.timestamp() ||
                receipt.currentSettledPosition().add(position.closingPosition()).signum() != 0) {
                throw new SettlementConflictException("Incorrect settlement offset for wallet " + wallet);
            }

            if (direction == SettlementDirection.PAYABLE) {
                paid = paid.add(receipt.amount());
            } else {
                received = received.add(receipt.amount());
            }

            completed++;
        }

        return new SettlementReconciliation(this.previous.settlementWindowId(), this.current.settlementWindowId(),
            payable, receivable, paid, received, expected, completed);
    }

    static SettlementReceipt verify(final SettlementReceipt receipt, final WalletId wallet,
                                    final SettlementWindowId previous, final SettlementWindowId current,
                                    final SettlementDirection direction, final BigDecimal amount)
        throws SettlementConflictException {

        final var delta = receipt.currentSettledPosition().subtract(receipt.previousSettledPosition());
        final var expected = direction == SettlementDirection.PAYABLE ? amount : amount.negate();

        if (!receipt.walletId().equals(wallet) || !receipt.previousWindowId().equals(previous) ||
            !receipt.currentWindowId().equals(current) || receipt.direction() != direction ||
            amount.signum() <= 0 || receipt.amount().compareTo(amount) != 0 || delta.compareTo(expected) != 0) {
            throw new SettlementConflictException("Conflicting posting for wallet " + wallet + " in window " + current);
        }

        return receipt;
    }
}
