package org.mojave.core.transaction.engine.transfer;

import org.mojave.core.wallet.contract.command.transfer.ReserveTransferCommand;
import org.mojave.core.wallet.contract.command.transfer.CommitTransferCommand;
import org.mojave.core.wallet.contract.command.ReleaseTransferCommand;
import org.mojave.core.wallet.contract.identifier.CommandId;
import org.mojave.core.wallet.contract.identifier.ReservationId;
import org.mojave.core.wallet.contract.identifier.TransferId;
import org.mojave.scheme.rule.identifier.transaction.TransactionId;
import java.time.Instant;
import java.util.Objects;

/** Uses caller-persisted command identities and complete, immutable transfer reservations. */
public abstract class TransferEngine<P> implements org.mojave.core.transaction.contract.engine.TransferEngine<P> {

    private final ReserveTransferCommand reserveTransfer;

    private final CommitTransferCommand commitTransfer;

    private final ReleaseTransferCommand releaseTransfer;

    protected TransferEngine(final ReserveTransferCommand reserveTransfer,
                             final CommitTransferCommand commitTransfer,
                             final ReleaseTransferCommand releaseTransfer) {

        this.reserveTransfer = Objects.requireNonNull(reserveTransfer);
        this.commitTransfer = Objects.requireNonNull(commitTransfer);
        this.releaseTransfer = Objects.requireNonNull(releaseTransfer);
    }

    @Override
    public ReservationId reserve(final CommandId commandId, final TransactionId transactionId,
                                 final Instant transactionAt, final P parameter,
                                 final ReservationParameterResolver<P> resolver) {

        final var input = new ReserveTransferCommand.Input(commandId, transactionId,
            resolver.sourceWalletId(parameter), resolver.destinationWalletId(parameter),
            resolver.currency(parameter), resolver.transferAmount(parameter), transactionAt,
            resolver.description(parameter));

        return this.reserveTransfer.execute(input).reservationId();
    }

    @Override
    public TransferId commit(final CommandId commandId, final ReservationId reservationId) {

        return this.commitTransfer.execute(new CommitTransferCommand.Input(commandId, reservationId)).transferId();
    }

    @Override
    public TransferId abort(final CommandId commandId, final ReservationId reservationId, final String reason) {

        return this.releaseTransfer.execute(
            new ReleaseTransferCommand.Input(commandId, reservationId, reason)).resolutionId();
    }
}
