package org.mojave.core.wallet.domain.component;

import lombok.RequiredArgsConstructor;
import org.mojave.component.jpa.routing.annotation.Write;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InvalidReservationException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementConflictException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoffNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.domain.model.PositionHistory;
import org.mojave.core.wallet.domain.model.WalletSettlement;
import org.mojave.core.wallet.domain.model.WalletSettlementCutoff;
import org.mojave.core.wallet.domain.repository.PositionHistoryRepository;
import org.mojave.core.wallet.domain.repository.WalletSettlementCutoffRepository;
import org.mojave.core.wallet.domain.repository.WalletSettlementRepository;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

/** Rebuilds domain history from durable engine receipts without repeating monetary operations. */
@Service
@RequiredArgsConstructor
public class WalletHistoryRecorder {

    private final WalletOperationEngine engine;

    private final PositionHistoryRepository positions;

    private final WalletSettlementCutoffRepository cutoffs;

    private final WalletSettlementRepository settlements;

    @Write
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public PositionHistory recordTransfer(final WalletOperationId reservationId) throws InvalidReservationException {

        final var receipt = this.engine.liquidity().lookupCommittedTransfer(reservationId);
        final var entry = new PositionHistory(receipt);
        final var existing = this.positions.findById(entry.getId());

        if (existing.isEmpty()) {
            return this.positions.save(entry);
        }

        final var saved = existing.get();

        if (!saved.getSourceWalletId().equals(receipt.source()) ||
            !saved.getDestinationWalletId().equals(receipt.destination()) ||
            saved.getAmount().compareTo(receipt.amount()) != 0 || !saved.getActionAt().equals(receipt.actionAt())) {
            throw new IllegalStateException("Conflicting position history for " + reservationId);
        }

        return saved;
    }

    @Write
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public WalletSettlementCutoff recordCutoff(final SettlementWindowId windowId)
        throws SettlementCutoffNotFoundException {

        final var receipt = this.engine.settlement().lookupCutoff(windowId);
        final var existing = this.cutoffs.findById(windowId);

        if (existing.isEmpty()) {
            return this.cutoffs.save(new WalletSettlementCutoff(receipt));
        }

        final var saved = existing.get();

        if (!saved.getWalletOperationId().equals(receipt.walletOperationId()) ||
            saved.getEngineTimestamp() != receipt.timestamp() || !saved.getActionAt().equals(receipt.actionAt())) {
            throw new IllegalStateException("Conflicting cutoff for " + windowId);
        }

        return saved;
    }

    @Write
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public WalletSettlement recordSettlement(final WalletId walletId, final SettlementWindowId windowId)
        throws SettlementNotFoundException, SettlementConflictException, SettlementCutoffNotFoundException {

        final var receipt = this.engine.settlement().lookupSettlement(walletId, windowId);
        final var entry = new WalletSettlement(receipt);

        this.recordCutoff(receipt.previousWindowId());
        this.recordCutoff(receipt.currentWindowId());

        final var existing = this.settlements.findByWalletIdAndCurrentWindowId(walletId, windowId);

        if (existing.isEmpty()) {
            return this.settlements.save(entry);
        }

        final var saved = existing.get();

        if (!saved.getId().equals(entry.getId()) || !saved.getPreviousWindowId().equals(receipt.previousWindowId()) ||
            saved.getDirection() != receipt.direction() || saved.getAmount().compareTo(receipt.amount()) != 0 ||
            saved.getPreviousSettledPosition().compareTo(receipt.previousSettledPosition()) != 0 ||
            saved.getCurrentSettledPosition().compareTo(receipt.currentSettledPosition()) != 0 ||
            saved.getEngineTimestamp() != receipt.timestamp() || !saved.getActionAt().equals(receipt.actionAt())) {
            throw new SettlementConflictException("Conflicting settlement for " + walletId + " in " + windowId);
        }

        return saved;
    }
}
