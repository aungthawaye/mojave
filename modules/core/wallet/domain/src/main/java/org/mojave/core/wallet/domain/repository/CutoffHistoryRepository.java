package org.mojave.core.wallet.domain.repository;

import org.hibernate.exception.ConstraintViolationException;
import org.mojave.component.jpa.routing.annotation.Write;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CutoffReceipt;
import org.mojave.core.wallet.domain.model.CutoffPosition;
import org.mojave.core.wallet.domain.model.CutoffWindow;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Repository
public class CutoffHistoryRepository {

    private final CutoffWindowRepository windows;
    private final CutoffPositionRepository positions;
    private final TransactionTemplate transaction;

    public CutoffHistoryRepository(final CutoffWindowRepository windows, final CutoffPositionRepository positions,
                                   final PlatformTransactionManager manager) {

        this.windows = windows;
        this.positions = positions;
        this.transaction = new TransactionTemplate(manager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Write
    public void save(final CutoffReceipt receipt) {

        try {

            this.transaction.executeWithoutResult(status -> {

                if (this.recorded(receipt)) {
                    return;
                }

                this.windows.saveAndFlush(new CutoffWindow(receipt));

                final var details = receipt.positions().stream()
                    .map(row -> new CutoffPosition(receipt.cutoffId(), row))
                    .toList();

                this.positions.saveAll(details);
            });

        } catch (final DataIntegrityViolationException | ConstraintViolationException failure) {

            // A concurrent writer may have inserted the same receipt. Check after rollback.
            final var recorded = this.transaction.execute(status -> this.recorded(receipt));

            if (!Boolean.TRUE.equals(recorded)) {
                throw failure;
            }
        }
    }

    private boolean recorded(final CutoffReceipt receipt) {

        final var id = receipt.cutoffId().getId();
        final var window = this.windows.findById(id);

        if (window.isEmpty()) {
            return false;
        }

        final var rows = this.positions.findByCutoffIdOrderByWalletIdAsc(id);

        if (!window.get().matches(receipt) || rows.size() != receipt.positions().size()) {
            throw new IllegalStateException("Conflicting cutoff history for " + id);
        }

        for (var index = 0; index < rows.size(); index++) {

            if (!rows.get(index).matches(receipt.positions().get(index))) {
                throw new IllegalStateException("Conflicting wallet history for cutoff " + id);
            }
        }

        return true;
    }
}
