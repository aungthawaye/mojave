package org.mojave.core.wallet.engine.tigerbeetle.task;

import com.tigerbeetle.Client;
import com.tigerbeetle.IdBatch;
import com.tigerbeetle.TransferBatch;
import com.tigerbeetle.TransferFlags;
import com.tigerbeetle.UInt128;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InvalidReservationException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferCode;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferIds;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CommittedTransfer;
import org.mojave.core.wallet.engine.tigerbeetle.support.Amounts;

import java.math.BigInteger;
import java.time.Instant;
import java.util.Arrays;

public record CommitTransfer(Client client, int ledger) {

    public void execute(final WalletOperationId reservation) throws InvalidReservationException {

        if (reservation == null || reservation.id() == null) {
            throw new InvalidReservationException();
        }

        final BigInteger send;
        final BigInteger receive;

        try {
            send = TransferIds.pendingSend(reservation);
            receive = TransferIds.pendingReceive(reservation);
        } catch (final IllegalArgumentException exception) {
            throw new InvalidReservationException("Invalid reservation ID.", exception);
        }

        this.verifyPair(send, receive);

        final var pair = new TransferBatch(2);
        pair.add();
        pair.setId(UInt128.asBytes(TransferIds.commitSend(reservation)));
        pair.setPendingId(UInt128.asBytes(send));
        pair.setAmount(TransferBatch.AMOUNT_MAX);
        pair.setFlags(TransferFlags.POST_PENDING_TRANSFER | TransferFlags.LINKED);

        pair.add();
        pair.setId(UInt128.asBytes(TransferIds.commitReceive(reservation)));
        pair.setPendingId(UInt128.asBytes(receive));
        pair.setAmount(TransferBatch.AMOUNT_MAX);
        pair.setFlags(TransferFlags.POST_PENDING_TRANSFER);

        final var status = LinkedPayment.submit(this.client, pair, reservation);

        switch (status) {
            case Created -> { }
            case Exists, IdAlreadyFailed, PendingTransferNotFound, PendingTransferNotPending,
                 PendingTransferAlreadyPosted, PendingTransferAlreadyVoided, PendingTransferExpired ->
                throw new InvalidReservationException();
            default -> throw new IllegalStateException("Transfer commitment failed with " + status);
        }
    }

    public CommittedTransfer lookup(final WalletOperationId reservation) throws InvalidReservationException {

        if (reservation == null || reservation.id() == null) {
            throw new InvalidReservationException();
        }

        try {

            final var send = TransferIds.pendingSend(reservation);
            final var receive = TransferIds.pendingReceive(reservation);
            final var ids = new IdBatch(UInt128.asBytes(TransferIds.commitSend(reservation)),
                UInt128.asBytes(TransferIds.commitReceive(reservation)));
            final var posted = this.client.lookupTransfers(ids);

            if (posted.getLength() != 2) {
                throw new InvalidReservationException();
            }

            final var pair = this.verifyPair(send, receive);
            posted.next();
            this.verifyPosting(posted, send, pair.amount(), true);
            posted.next();
            this.verifyPosting(posted, receive, pair.amount(), false);

            return new CommittedTransfer(reservation, pair.source(), pair.destination(),
                Amounts.fromUnits(pair.amount()), Instant.ofEpochSecond(0, posted.getTimestamp()));

        } catch (final IllegalArgumentException exception) {
            throw new InvalidReservationException("Invalid reservation ID.", exception);

        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Interrupted while reading committed transfers.", exception);
        }
    }

    private void verifyPosting(final TransferBatch leg, final BigInteger pendingId,
                               final BigInteger amount, final boolean linked) throws InvalidReservationException {

        final var flags = TransferFlags.POST_PENDING_TRANSFER | (linked ? TransferFlags.LINKED : 0);

        if (leg.getLedger() != this.ledger || leg.getFlags() != flags ||
            !pendingId.equals(UInt128.asBigInteger(leg.getPendingId())) || !amount.equals(leg.getAmount())) {
            throw new InvalidReservationException();
        }
    }

    private record Pair(WalletId source, WalletId destination, BigInteger amount) { }

    private Pair verifyPair(final BigInteger send, final BigInteger receive) throws InvalidReservationException {

        final var ids = new IdBatch(UInt128.asBytes(send), UInt128.asBytes(receive));
        final TransferBatch pending;

        try {
            pending = this.client.lookupTransfers(ids);
        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Interrupted while reading pending transfers.", exception);
        }

        if (pending.getLength() != 2) {
            throw new InvalidReservationException();
        }

        pending.next();
        final var source = this.verifyLeg(pending, send, true);
        final var amount = pending.getAmount();
        final var metadata = pending.getUserData128();

        pending.next();
        final var destination = this.verifyLeg(pending, receive, false);

        if (source.equals(destination) || amount.signum() <= 0 || !amount.equals(pending.getAmount()) ||
            !Arrays.equals(metadata, pending.getUserData128())) {
            throw new InvalidReservationException();
        }

        return new Pair(source, destination, amount);
    }

    private WalletId verifyLeg(final TransferBatch leg, final BigInteger expectedId,
                               final boolean send) throws InvalidReservationException {

        final var code = send ? TransferCode.PAYMENT_SEND : TransferCode.PAYMENT_RECEIVE;
        final var flags = TransferFlags.PENDING | (send ? TransferFlags.LINKED : 0);
        final var liquidity = UInt128.asBigInteger(send ? leg.getDebitAccountId() : leg.getCreditAccountId());
        final var position = UInt128.asBigInteger(send ? leg.getCreditAccountId() : leg.getDebitAccountId());

        // The low 64 bits encode the owner. Rebuild both full IDs to verify role and ledger.
        final var wallet = new WalletId(liquidity.longValue());

        if (!expectedId.equals(UInt128.asBigInteger(leg.getId())) || leg.getLedger() != this.ledger ||
            leg.getCode() != code.code() || leg.getFlags() != flags || leg.getTimeout() != 0 ||
            !liquidity.equals(AccountIds.liquidity(wallet, this.ledger)) ||
            !position.equals(AccountIds.position(wallet, this.ledger))) {
            throw new InvalidReservationException();
        }

        return wallet;
    }
}
