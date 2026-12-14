package org.mojave.core.wallet.domain.component;

import lombok.RequiredArgsConstructor;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoff;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.contract.exception.InvalidReservationException;
import org.mojave.core.wallet.contract.exception.WalletOperationException;
import org.mojave.core.wallet.domain.repository.HistoryRecoveryQueue;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.wallet.WalletUpdateId;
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

    public void commit(final WalletUpdateId updateId) {

        final var id = new WalletOperationId(updateId.getId());
        final var attempt = this.queue.transfer(id);

        try {

            this.engine.liquidity().commit(id);

        } catch (final WalletOperationEngine.InvalidReservationException rejected) {

            // An already posted reservation is successful only if the engine confirms both legs.
            try {
                this.engine.liquidity().lookupCommittedTransfer(id);
            } catch (final WalletOperationEngine.InvalidReservationException missing) {

                this.queue.complete(attempt);

                throw new InvalidReservationException(updateId);
            }
        }

        this.finish(attempt, () -> this.recorder.recordTransfer(id));
    }

    public SettlementCutoff cutoff(final SettlementWindowId window, final WalletCall<SettlementCutoff> post) {

        final var attempt = this.queue.cutoff(window);
        final var receipt = this.post(attempt, post);
        this.finish(attempt, () -> this.recorder.recordCutoff(window));

        return receipt;
    }

    public SettlementReceipt settlement(final WalletId wallet, final SettlementWindowId window,
                                        final WalletCall<SettlementReceipt> post) {

        final var attempt = this.queue.settlement(wallet, window);
        final var receipt = this.post(attempt, post);
        this.finish(attempt, () -> this.recorder.recordSettlement(wallet, window));

        return receipt;
    }

    private <T> T post(final String attempt, final WalletCall<T> post) {

        try {
            return WalletCall.read(post);

        } catch (final WalletOperationException rejected) {

            this.queue.complete(attempt);

            throw rejected;
        }
    }

    private void finish(final String attempt, final WalletCall<?> record) {

        try {
            WalletCall.read(record);

        } catch (final DataIntegrityViolationException concurrentInsert) {
            // A competing writer may have inserted the same receipt. Verify it in a fresh transaction.
            WalletCall.read(record);
        }

        this.queue.complete(attempt);
    }

    @Scheduled(fixedDelayString = "${wallet.history.recovery.delay:30000}")
    public void recover() {

        for (final var attempt : this.queue.claim()) {

            try {

                if (attempt.reservation() != null) {
                    this.recorder.recordTransfer(attempt.reservation());
                } else if (attempt.wallet() == null) {
                    this.recorder.recordCutoff(attempt.window());
                } else {
                    this.recorder.recordSettlement(attempt.wallet(), attempt.window());
                }

                this.queue.complete(attempt.id());

            } catch (final Exception failure) {
                LOGGER.warn("Wallet history recovery pending for attempt {}", attempt.id(), failure);
            }
        }
    }
}
