package org.mojave.core.wallet.engine.tigerbeetle.task;

import com.tigerbeetle.Client;
import com.tigerbeetle.CreateTransferStatus;
import com.tigerbeetle.TransferBatch;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;

final class LinkedPayment {

    private LinkedPayment() { }

    static CreateTransferStatus submit(final Client client, final TransferBatch pair,
                                       final WalletOperationId reservation) {

        try {

            final var results = client.createTransfers(pair);

            if (results.getLength() != 2) {
                throw new IllegalStateException("Incomplete payment response for " + reservation.id());
            }

            results.next();
            final var first = results.getStatus();

            results.next();
            final var second = results.getStatus();

            if (first == CreateTransferStatus.Created && second == CreateTransferStatus.Created) {
                return CreateTransferStatus.Created;
            }

            final var rejection = first == CreateTransferStatus.LinkedEventFailed ? second : first;

            if (rejection == CreateTransferStatus.LinkedEventFailed ||
                first == CreateTransferStatus.Created || second == CreateTransferStatus.Created) {
                throw new IllegalStateException("Unexpected linked payment result for " + reservation.id());
            }

            return rejection;
        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Unknown payment outcome for reservation " + reservation.id(), exception);
        }
    }
}
