package org.mojave.core.wallet.domain.command.transfer;

import lombok.RequiredArgsConstructor;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CommittedTransfer;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.contract.exception.InvalidReservationException;
import org.mojave.core.wallet.domain.model.TransferReservation;
import org.mojave.core.wallet.domain.model.TransferReservationId;
import org.mojave.scheme.rule.identifier.wallet.EngineOperationId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class WalletHistoryRecovery {

    private static final Logger LOGGER = LoggerFactory.getLogger(WalletHistoryRecovery.class);

    private final WalletOperationEngine engine;
    private final HistoryRecoveryQueue queue;
    private final WalletHistoryRecorder recorder;

    public void commit(final EngineOperationId engineOperationId) {

        final var reservationId = new TransferReservationId(engineOperationId.getId());
        final var reservation = this.recorder.beginCommit(reservationId);
        final var id = reservationId.toOperationId();

        // Existing queue entries and reservations without a confirmed domain row still need recovery.
        final var legacyAttempt = reservation == null ? this.queue.transfer(id) : null;
        final var receipt = this.commitOrRecover(engineOperationId, id, legacyAttempt, reservation);

        this.finish(legacyAttempt, receipt);
    }

    private CommittedTransfer commitOrRecover(final EngineOperationId engineOperationId, final WalletOperationId id,
                                              final String legacyAttempt, final TransferReservation reservation) {

        final var liquidity = this.engine.liquidity();

        if (reservation == null || reservation.getStatus() != TransferReservation.Status.COMMITTED) {

            try {

                if (reservation != null) {
                    return liquidity.commitReserved(reservation.transfer());
                }

                // Legacy and unconfirmed reservations require engine verification.
                return liquidity.commit(id);

            } catch (final WalletOperationEngine.InvalidReservationException rejected) {
                // Another worker may have already posted the transfer. Verify both legs below.
            }
        }

        try {
            return liquidity.lookupCommittedTransfer(id);
        } catch (final WalletOperationEngine.InvalidReservationException missing) {

            if (legacyAttempt != null) {
                this.queue.complete(legacyAttempt);
            }

            throw new InvalidReservationException(engineOperationId);
        }
    }

    private void finish(final String legacyAttempt, final CommittedTransfer receipt) {

        try {
            this.recorder.recordTransfer(receipt);
        } catch (final DataIntegrityViolationException concurrentInsert) {
            // A competing writer may have inserted the same receipt. Verify it in a fresh transaction.
            this.recorder.recordTransfer(receipt);
        }

        if (legacyAttempt != null) {
            this.queue.complete(legacyAttempt);
        }
    }

    @Scheduled(fixedDelayString = "${wallet.history.recovery.delay:30000}")
    public void recover() {

        for (final var id : this.recorder.claimCommitments()) {
            this.recover(id, null);
        }

        for (final var attempt : this.queue.claim()) {
            this.recover(attempt.reservation(), attempt.id());
        }
    }

    private void recover(final WalletOperationId id, final String legacyAttempt) {

        try {

            final var receipt = this.engine.liquidity().lookupCommittedTransfer(id);

            this.finish(legacyAttempt, receipt);

        } catch (final Exception failure) {
            LOGGER.warn("Wallet history recovery pending for reservation {}", id, failure);
        }
    }
}
