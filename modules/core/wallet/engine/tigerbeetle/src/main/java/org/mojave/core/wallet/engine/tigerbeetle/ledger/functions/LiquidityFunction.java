package org.mojave.core.wallet.engine.tigerbeetle.ledger.functions;

import com.tigerbeetle.Client;
import com.tigerbeetle.CreateTransferStatus;
import com.tigerbeetle.IdBatch;
import com.tigerbeetle.TransferBatch;
import com.tigerbeetle.TransferFlags;
import com.tigerbeetle.UInt128;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashBalanceLimitExceededException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientCashException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientLiquidityException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InvalidReservationException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.ReservedTransfer;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.engine.tigerbeetle.exception.LiquidityReceiptUnavailableException;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.Ledger;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.Wallet;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.transfer.TransferCode;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.transfer.TransferIds;
import org.mojave.core.wallet.engine.tigerbeetle.support.Amounts;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.util.Arrays;

public final class LiquidityFunction {

    private LiquidityFunction() { }

    public record LiquidityReceipt(WalletOperationId operationId, WalletId walletId, BigDecimal amount,
                                   BigDecimal previousBalance, BigDecimal currentBalance, Instant actionAt) { }

    public record ReservationReceipt(WalletOperationId reservationId, WalletId sourceWalletId,
                                     WalletId destinationWalletId, BigDecimal amount, Instant actionAt) { }

    public record CommitmentReceipt(WalletOperationId reservationId, WalletId sourceWalletId,
                                    WalletId destinationWalletId, BigDecimal amount, Instant actionAt) { }

    public static LiquidityReceipt allocate(final Wallet wallet, final BigDecimal amount, final byte[] metadata)
        throws WalletIdNotFoundException, InsufficientCashException {

        final var units = Amounts.toUnits(amount);

        final var batch = new TransferBatch(1);
        batch.add();
        batch.setLedger(wallet.ledger().id());
        batch.setDebitAccountId(UInt128.asBytes(wallet.cash().id()));
        batch.setCreditAccountId(UInt128.asBytes(wallet.liquidity().id()));
        batch.setAmount(units);
        batch.setCode(TransferCode.ALLOCATE_LIQUIDITY.code());
        batch.setUserData128(metadata);

        final var posted = CashFunction.postDebit(wallet, batch);
        final var current = liquidityAt(wallet, posted.operation(), posted.timestamp());
        final var allocated = Amounts.fromUnits(units);

        return new LiquidityReceipt(posted.operation(), wallet.id(), allocated,
            current.subtract(allocated), current, Instant.ofEpochSecond(0, posted.timestamp()));
    }

    public static LiquidityReceipt release(final Wallet wallet, final BigDecimal amount)
        throws WalletIdNotFoundException, InsufficientLiquidityException, CashBalanceLimitExceededException {

        final var units = Amounts.toUnits(amount);

        final var batch = new TransferBatch(1);
        batch.add();
        batch.setLedger(wallet.ledger().id());
        batch.setDebitAccountId(UInt128.asBytes(wallet.liquidity().id()));
        batch.setCreditAccountId(UInt128.asBytes(wallet.cash().id()));
        batch.setAmount(units);
        batch.setCode(TransferCode.RELEASE_LIQUIDITY.code());

        final var posted = CashFunction.postCredit(wallet, batch);
        final var current = liquidityAt(wallet, posted.operation(), posted.timestamp());
        final var released = Amounts.fromUnits(units);

        return new LiquidityReceipt(posted.operation(), wallet.id(), released,
            current.add(released), current, Instant.ofEpochSecond(0, posted.timestamp()));
    }

    public static LiquidityReceipt recover(final Wallet wallet, final WalletOperationId operation)
        throws InterruptedException {

        final var ledger = wallet.ledger();
        final var cash = wallet.cash().id();
        final var liquidity = wallet.liquidity().id();
        final var transfer = ledger.client().lookupTransfers(new IdBatch(UInt128.asBytes(operation.id())));

        if (!transfer.next()) {
            throw new IllegalArgumentException("Unknown liquidity operation " + operation.id());
        }

        final var allocation = transfer.getCode() == TransferCode.ALLOCATE_LIQUIDITY.code();

        if ((!allocation && transfer.getCode() != TransferCode.RELEASE_LIQUIDITY.code()) ||
            transfer.getLedger() != ledger.id() || transfer.getFlags() != 0 ||
            !UInt128.asBigInteger(transfer.getDebitAccountId()).equals(allocation ? cash : liquidity) ||
            !UInt128.asBigInteger(transfer.getCreditAccountId()).equals(allocation ? liquidity : cash)) {
            throw new IllegalArgumentException("Operation does not match this wallet's liquidity journal.");
        }

        final var timestamp = transfer.getTimestamp();
        final var amount = Amounts.fromUnits(transfer.getAmount());
        final var current = liquidityAt(wallet, operation, timestamp);
        final var previous = allocation ? current.subtract(amount) : current.add(amount);

        return new LiquidityReceipt(operation, wallet.id(), amount,
            previous, current, Instant.ofEpochSecond(0, timestamp));
    }

    private static BigDecimal liquidityAt(final Wallet wallet, final WalletOperationId operation,
                                          final long timestamp) {

        try {
            return AccountFunction.postedBalance(wallet, wallet.liquidity(), timestamp);
        } catch (final InterruptedException | RuntimeException exception) {

            if (exception instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }

            throw new LiquidityReceiptUnavailableException(operation, timestamp, exception);
        }
    }

    public static ReservationReceipt reserve(final Wallet source, final Wallet destination,
                                             final WalletOperationId reservation,
                                             final BigDecimal amount, final byte[] metadata)
        throws InsufficientLiquidityException, WalletIdNotFoundException {

        final var ledger = source.ledger();

        if (ledger != destination.ledger() || source.id().equals(destination.id())) {
            throw new IllegalArgumentException("Transfers require distinct wallets on the same ledger.");
        }

        final var units = Amounts.toUnits(amount);

        final var pair = new TransferBatch(2);
        pair.add();
        pair.setId(UInt128.asBytes(TransferIds.pendingSend(reservation)));
        pair.setLedger(ledger.id());
        pair.setDebitAccountId(UInt128.asBytes(source.liquidity().id()));
        pair.setCreditAccountId(UInt128.asBytes(source.position().id()));
        pair.setAmount(units);
        pair.setCode(TransferCode.PAYMENT_SEND.code());
        pair.setUserData128(metadata);
        pair.setFlags(TransferFlags.PENDING | TransferFlags.LINKED);

        pair.add();
        pair.setId(UInt128.asBytes(TransferIds.pendingReceive(reservation)));
        pair.setLedger(ledger.id());
        pair.setDebitAccountId(UInt128.asBytes(destination.position().id()));
        pair.setCreditAccountId(UInt128.asBytes(destination.liquidity().id()));
        pair.setAmount(units);
        pair.setCode(TransferCode.PAYMENT_RECEIVE.code());
        pair.setUserData128(metadata);
        pair.setFlags(TransferFlags.PENDING);

        final var result = submit(ledger.client(), pair, reservation);

        return switch (result.status()) {
            case Created -> new ReservationReceipt(reservation, source.id(), destination.id(),
                Amounts.fromUnits(units), Instant.ofEpochSecond(0, result.timestamp()));
            case DebitAccountNotFound, CreditAccountNotFound -> throw new WalletIdNotFoundException();
            case ExceedsCredits -> throw new InsufficientLiquidityException();
            default -> throw new IllegalStateException("Transfer reservation failed with " + result.status());
        };
    }

    public static CommitmentReceipt commit(final Ledger ledger, final WalletOperationId id)
        throws InvalidReservationException {

        final var legs = pendingIds(id);
        final var payment = readPending(ledger, legs.send(), legs.receive());

        return commitReserved(ledger, new ReservedTransfer(
            id, payment.source(), payment.destination(), Amounts.fromUnits(payment.amount())));
    }

    public static CommitmentReceipt commitReserved(final Ledger ledger, final ReservedTransfer reservation)
        throws InvalidReservationException {

        final var id = reservation.reservationId();
        final var legs = pendingIds(id);
        final var source = ledger.wallet(reservation.source());
        final var destination = ledger.wallet(reservation.destination());

        // Match the original accounts and ledger, and always post the full pending amount.
        final var pair = new TransferBatch(2);
        pair.add();
        pair.setId(UInt128.asBytes(TransferIds.commitSend(id)));
        pair.setPendingId(UInt128.asBytes(legs.send()));
        pair.setLedger(ledger.id());
        pair.setDebitAccountId(UInt128.asBytes(source.liquidity().id()));
        pair.setCreditAccountId(UInt128.asBytes(source.position().id()));
        pair.setAmount(TransferBatch.AMOUNT_MAX);
        pair.setFlags(TransferFlags.POST_PENDING_TRANSFER | TransferFlags.LINKED);

        pair.add();
        pair.setId(UInt128.asBytes(TransferIds.commitReceive(id)));
        pair.setPendingId(UInt128.asBytes(legs.receive()));
        pair.setLedger(ledger.id());
        pair.setDebitAccountId(UInt128.asBytes(destination.position().id()));
        pair.setCreditAccountId(UInt128.asBytes(destination.liquidity().id()));
        pair.setAmount(TransferBatch.AMOUNT_MAX);
        pair.setFlags(TransferFlags.POST_PENDING_TRANSFER);

        final var result = submit(ledger.client(), pair, id);

        return switch (result.status()) {
            case Created -> new CommitmentReceipt(id, reservation.source(), reservation.destination(),
                reservation.amount(), Instant.ofEpochSecond(0, result.timestamp()));
            case Exists, IdAlreadyFailed, PendingTransferNotFound, PendingTransferNotPending,
                 PendingTransferAlreadyPosted, PendingTransferAlreadyVoided, PendingTransferExpired ->
                throw new InvalidReservationException();
            default -> throw new IllegalStateException("Transfer commitment failed with " + result.status());
        };
    }

    public static CommitmentReceipt lookupCommittedTransfer(final Ledger ledger, final WalletOperationId id)
        throws InvalidReservationException {

        final var legs = pendingIds(id);

        try {

            final var ids = new IdBatch(UInt128.asBytes(TransferIds.commitSend(id)),
                UInt128.asBytes(TransferIds.commitReceive(id)));
            final var posted = ledger.client().lookupTransfers(ids);

            if (posted.getLength() != 2) {
                throw new InvalidReservationException();
            }

            final var pair = readPending(ledger, legs.send(), legs.receive());
            posted.next();
            verifyPosting(ledger, posted, legs.send(), pair.amount(), true);
            posted.next();
            verifyPosting(ledger, posted, legs.receive(), pair.amount(), false);

            return new CommitmentReceipt(id, pair.source(), pair.destination(),
                Amounts.fromUnits(pair.amount()), Instant.ofEpochSecond(0, posted.getTimestamp()));

        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Interrupted while reading committed transfers.", exception);
        }
    }

    private static void verifyPosting(final Ledger ledger, final TransferBatch leg, final BigInteger pendingId,
                                      final BigInteger amount, final boolean linked)
        throws InvalidReservationException {

        final var flags = TransferFlags.POST_PENDING_TRANSFER | (linked ? TransferFlags.LINKED : 0);

        if (leg.getLedger() != ledger.id() || leg.getFlags() != flags ||
            !pendingId.equals(UInt128.asBigInteger(leg.getPendingId())) || !amount.equals(leg.getAmount())) {
            throw new InvalidReservationException();
        }
    }

    private record PendingIds(BigInteger send, BigInteger receive) { }

    private record PendingPayment(WalletId source, WalletId destination, BigInteger amount) { }

    private record LinkedResult(CreateTransferStatus status, long timestamp) { }

    private static PendingIds pendingIds(final WalletOperationId id) throws InvalidReservationException {

        if (id == null || id.id() == null) {
            throw new InvalidReservationException();
        }

        try {
            return new PendingIds(TransferIds.pendingSend(id), TransferIds.pendingReceive(id));
        } catch (final IllegalArgumentException exception) {
            throw new InvalidReservationException("Invalid reservation ID.", exception);
        }
    }

    private static PendingPayment readPending(final Ledger ledger, final BigInteger send, final BigInteger receive)
        throws InvalidReservationException {

        final var ids = new IdBatch(UInt128.asBytes(send), UInt128.asBytes(receive));
        final TransferBatch pending;

        try {
            pending = ledger.client().lookupTransfers(ids);
        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Interrupted while reading pending transfers.", exception);
        }

        if (pending.getLength() != 2) {
            throw new InvalidReservationException();
        }

        pending.next();
        final var source = verifyLeg(ledger, pending, send, true);
        final var amount = pending.getAmount();
        final var metadata = pending.getUserData128();

        pending.next();
        final var destination = verifyLeg(ledger, pending, receive, false);

        if (source.equals(destination) || amount.signum() <= 0 || !amount.equals(pending.getAmount()) ||
            !Arrays.equals(metadata, pending.getUserData128())) {
            throw new InvalidReservationException();
        }

        return new PendingPayment(source, destination, amount);
    }

    private static WalletId verifyLeg(final Ledger ledger, final TransferBatch leg,
                                      final BigInteger expectedId, final boolean send)
        throws InvalidReservationException {

        final var code = send ? TransferCode.PAYMENT_SEND : TransferCode.PAYMENT_RECEIVE;
        final var flags = TransferFlags.PENDING | (send ? TransferFlags.LINKED : 0);
        final var liquidity = UInt128.asBigInteger(send ? leg.getDebitAccountId() : leg.getCreditAccountId());
        final var position = UInt128.asBigInteger(send ? leg.getCreditAccountId() : leg.getDebitAccountId());

        // The low 64 bits encode the owner. Rebuild both full IDs to verify role and ledger.
        final var wallet = ledger.wallet(new WalletId(liquidity.longValue()));

        if (!expectedId.equals(UInt128.asBigInteger(leg.getId())) || leg.getLedger() != ledger.id() ||
            leg.getCode() != code.code() || leg.getFlags() != flags || leg.getTimeout() != 0 ||
            !liquidity.equals(wallet.liquidity().id()) ||
            !position.equals(wallet.position().id())) {
            throw new InvalidReservationException();
        }

        return wallet.id();
    }

    private static LinkedResult submit(final Client client, final TransferBatch pair,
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
                return new LinkedResult(second, results.getTimestamp());
            }

            final var rejection = first == CreateTransferStatus.LinkedEventFailed ? second : first;

            if (rejection == CreateTransferStatus.LinkedEventFailed ||
                first == CreateTransferStatus.Created || second == CreateTransferStatus.Created) {
                throw new IllegalStateException("Unexpected linked payment result for " + reservation.id());
            }

            return new LinkedResult(rejection, 0);
        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Unknown payment outcome for reservation " + reservation.id(), exception);
        }
    }
}
