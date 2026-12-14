package org.mojave.core.wallet.engine.tigerbeetle.transfer;

import com.tigerbeetle.UInt128;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

public final class TransferIds {

    private static final int TAG_BITS = 4;
    private static final int TAG_MASK = (1 << TAG_BITS) - 1;

    private static final int POSTED = 1;
    private static final int RESERVATION = 2;
    private static final int PENDING_SEND = 3;
    private static final int PENDING_RECEIVE = 4;
    private static final int COMMIT_SEND = 5;
    private static final int COMMIT_RECEIVE = 6;

    private static final int CASH_CREDIT = 7;

    private static final int SETTLEMENT_CUTOFF = 8;

    private static final int SETTLEMENT = 9;
    private static final int SETTLEMENT_ORDER = 10;

    private TransferIds() { }

    public static WalletOperationId newOperation() {

        return generate(POSTED);
    }

    // Every writer crediting Cash must claim the same ID for the same cumulative credit total.
    public static WalletOperationId cashCredit(final BigInteger cashId, final BigInteger creditsPosted) {

        return cashCredit(cashId, creditsPosted, 0);
    }

    public static WalletOperationId cashCredit(final BigInteger cashId, final BigInteger creditsPosted,
                                               final int failedIds) {

        try {

            final var digest = MessageDigest.getInstance("SHA-256");
            digest.update(UInt128.asBytes(cashId));
            digest.update(UInt128.asBytes(creditsPosted));

            if (failedIds > 0) {
                digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(failedIds).array());
            }

            final var hash = digest.digest();
            final var prefix = new BigInteger(1, Arrays.copyOf(hash, UInt128.SIZE)).shiftRight(TAG_BITS);

            return new WalletOperationId(prefix.shiftLeft(TAG_BITS).or(BigInteger.valueOf(CASH_CREDIT)));
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    public static WalletOperationId settlementCutoff(final int ledger, final SettlementWindowId windowId) {

        final var key = UInt128.asBigInteger(windowId.getId(), Integer.toUnsignedLong(ledger));

        return new WalletOperationId(key.shiftLeft(TAG_BITS).or(BigInteger.valueOf(SETTLEMENT_CUTOFF)));
    }

    public static WalletOperationId settlement(final int ledger, final SettlementWindowId windowId,
                                                final WalletId walletId) {

        return settlementKey(ledger, walletId, windowId.getId(), SETTLEMENT);
    }

    public static WalletOperationId settlementOrder(final int ledger, final WalletId walletId,
                                                     final long lastPostingTimestamp) {

        return settlementKey(ledger, walletId, lastPostingTimestamp, SETTLEMENT_ORDER);
    }

    private static WalletOperationId settlementKey(final int ledger, final WalletId walletId,
                                                    final long reference, final int tag) {

        final var key = ByteBuffer.allocate(Integer.BYTES + 2 * Long.BYTES)
            .putInt(ledger).putLong(walletId.getId()).putLong(reference).array();

        try {

            final var hash = MessageDigest.getInstance("SHA-256").digest(key);
            final var prefix = new BigInteger(1, Arrays.copyOf(hash, UInt128.SIZE)).shiftRight(TAG_BITS);

            return new WalletOperationId(prefix.shiftLeft(TAG_BITS).or(BigInteger.valueOf(tag)));
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    public static WalletOperationId newReservation() {

        return generate(RESERVATION);
    }

    public static BigInteger pendingSend(final WalletOperationId reservation) {

        return derive(reservation, PENDING_SEND);
    }

    public static BigInteger pendingReceive(final WalletOperationId reservation) {

        return derive(reservation, PENDING_RECEIVE);
    }

    public static BigInteger commitSend(final WalletOperationId reservation) {

        return derive(reservation, COMMIT_SEND);
    }

    public static BigInteger commitReceive(final WalletOperationId reservation) {

        return derive(reservation, COMMIT_RECEIVE);
    }

    private static WalletOperationId generate(final int tag) {

        final var id = UInt128.asBigInteger(UInt128.id()).shiftLeft(TAG_BITS);

        if (id.bitLength() > 128) {
            throw new IllegalStateException("Transfer ID cannot accommodate the role tag.");
        }

        return new WalletOperationId(id.or(BigInteger.valueOf(tag)));
    }

    private static BigInteger derive(final WalletOperationId reservation, final int tag) {

        final var id = reservation.id();

        if (id.signum() <= 0 || id.bitLength() > 128 || (id.intValue() & TAG_MASK) != RESERVATION) {
            throw new IllegalArgumentException("Invalid TigerBeetle reservation ID.");
        }

        return id.add(BigInteger.valueOf(tag - RESERVATION));
    }
}
