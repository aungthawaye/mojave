package org.mojave.core.wallet.domain.command.transfer;

import lombok.RequiredArgsConstructor;
import org.mojave.component.jpa.routing.annotation.Write;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CommittedTransfer;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.contract.exception.InvalidReservationException;
import org.mojave.core.wallet.domain.model.PositionHistory;
import org.mojave.core.wallet.domain.model.TransferReservation;
import org.mojave.core.wallet.domain.model.TransferReservationId;
import org.springframework.transaction.annotation.Isolation;

import java.time.Instant;
import java.util.List;
import org.mojave.core.wallet.domain.repository.PositionHistoryRepository;
import org.mojave.core.wallet.domain.repository.TransferReservationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

/** Rebuilds domain history from durable engine receipts without repeating monetary operations. */
@Service
@RequiredArgsConstructor
public class WalletHistoryRecorder {

    private final PositionHistoryRepository positions;
    private final TransferReservationRepository reservations;

    @Write
    @Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.READ_COMMITTED)
    public TransferReservation beginCommit(final TransferReservationId id) {

        final var reservation = this.reservations.selectForUpdate(id).orElse(null);

        if (reservation == null || reservation.getStatus() == TransferReservation.Status.REQUESTED) {
            // The engine must verify legacy and unconfirmed holds before posting.
            return null;
        }

        if (reservation.getStatus() == TransferReservation.Status.REJECTED) {
            throw new InvalidReservationException(id.toEngineOperationId());
        }

        if (reservation.getStatus() == TransferReservation.Status.RESERVED) {
            reservation.beginCommit(Instant.now());
        }

        return reservation;
    }

    @Write
    @Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.READ_COMMITTED)
    public List<WalletOperationId> claimCommitments() {

        final var now = Instant.now();
        final var due = this.reservations.claimDue(now.getEpochSecond());

        for (final var reservation : due) {
            reservation.scheduleRetry(now);
        }

        return due.stream()
                  .map(reservation -> reservation.getId().toOperationId())
                  .toList();
    }

    @Write
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public PositionHistory recordTransfer(final CommittedTransfer receipt) {

        final var entry = new PositionHistory(receipt);
        final var id = new TransferReservationId(receipt.reservationId().id());
        final var reservation = this.reservations.selectForUpdate(id).orElse(null);

        if (reservation != null) {

            final var pending = reservation.getStatus() == TransferReservation.Status.COMMITTING;

            reservation.commit(receipt);

            // Only the lock holder can move COMMITTING to COMMITTED. Both writes commit together.
            if (pending) {
                return this.positions.save(entry);
            }
        }

        final var existing = this.positions.findById(entry.getId());

        if (existing.isEmpty()) {
            return this.positions.save(entry);
        }

        final var saved = existing.get();

        if (!saved.getSourceWalletId().equals(receipt.source()) ||
            !saved.getDestinationWalletId().equals(receipt.destination()) ||
            saved.getAmount().compareTo(receipt.amount()) != 0 || !saved.getActionAt().equals(receipt.actionAt())) {
            throw new IllegalStateException("Conflicting position history for " + receipt.reservationId());
        }

        return saved;
    }
}
