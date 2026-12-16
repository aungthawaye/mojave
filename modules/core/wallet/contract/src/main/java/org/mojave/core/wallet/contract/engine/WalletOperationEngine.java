package org.mojave.core.wallet.contract.engine;

import org.mojave.core.wallet.contract.command.position.CutoffId;
import java.util.List;
import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;

/**
 * Wallet-to-wallet operations supporting immediate and two-phase transfers.
 * Fund operations move funds between wallets or record external deposits and withdrawals.
 * Implementations must apply both sides atomically.
 *
 * <p>Deposit generates a new operation identifier on each call and is not idempotent.
 * Other operations may also generate new identifiers; callers must not blindly retry.
 * Transfer and reservation IDs identify durable engine records.
 * Long-valued operation results remain engine references, such as TigerBeetle timestamps.
 */
public interface WalletOperationEngine {

    AccountOperations account();

    LiquidityOperations liquidity();

    PositionOperations position();

    record CutoffPositionReceipt(WalletId walletId, BigDecimal openingPosition, BigDecimal closingPosition,
                                 BigDecimal payable, BigDecimal receivable) {

        public CutoffPositionReceipt {

            if (payable.signum() < 0 || receivable.signum() < 0 ||
                (payable.signum() != 0 && receivable.signum() != 0) ||
                closingPosition.subtract(openingPosition).compareTo(receivable.subtract(payable)) != 0) {
                throw new IllegalStateException("Invalid cutoff amounts for wallet " + walletId);
            }
        }
    }

    record CutoffReceipt(CutoffId cutoffId, CutoffId previousCutoffId, long engineTimestamp, Instant cutoffAt,
                         BigDecimal totalPayable, BigDecimal totalReceivable, List<CutoffPositionReceipt> positions) {

        public CutoffReceipt {

            positions = List.copyOf(positions);

            if (totalPayable.compareTo(totalReceivable) != 0 ||
                totalPayable.compareTo(positions.stream().map(CutoffPositionReceipt::payable)
                    .reduce(BigDecimal.ZERO, BigDecimal::add)) != 0 ||
                totalReceivable.compareTo(positions.stream().map(CutoffPositionReceipt::receivable)
                    .reduce(BigDecimal.ZERO, BigDecimal::add)) != 0) {
                throw new IllegalStateException("Unbalanced cutoff " + cutoffId);
            }
        }
    }

    interface PositionOperations {

        /** Close a window or replay its original receipt. The engine determines predecessor order. */
        CutoffReceipt cutoff(CutoffId cutoffId);

        WalletBalance balance(WalletId walletId) throws WalletIdNotFoundException;

        WalletBalance snapshot(WalletId walletId, long timestamp) throws WalletIdNotFoundException;

        default BigDecimal positionAt(final WalletId walletId, final long timestamp)
            throws WalletIdNotFoundException {

            return this.snapshot(walletId, timestamp).position();
        }
    }

    /** Timestamp is the requested engine boundary for a snapshot and zero for a live read. */
    record WalletBalance(WalletId walletId, BigDecimal cash, BigDecimal liquidity, BigDecimal reserved,
                         BigDecimal position, long timestamp) {

        public WalletBalance {

            if (cash.signum() < 0 || reserved.signum() < 0 || liquidity.compareTo(reserved) < 0) {
                throw new IllegalStateException("Invalid wallet balances for " + walletId);
            }
        }

        public BigDecimal availableLiquidity() {

            return this.liquidity.subtract(this.reserved);
        }

    }

    interface AccountOperations {

        long create(final WalletId walletId, String userData1,
                    String userData2, String userData3) throws DuplicateWalletIdException;

        long terminate(final WalletId walletId);

    }

    interface LiquidityOperations {

        CashReceipt deposit(final WalletId walletId,
                            final BigDecimal amount, final String userData1,
                            final String userData2, final String userData3)
            throws WalletIdNotFoundException, CashBalanceLimitExceededException;

        CashReceipt withdraw(final WalletId walletId,
                             final BigDecimal amount, final String userData1,
                             final String userData2, final String userData3)
            throws WalletIdNotFoundException, InsufficientCashException;

        WalletOperationId allocate(final WalletId walletId,
                                   final BigDecimal amount, final String userData1,
                                   final String userData2, final String userData3)
            throws WalletIdNotFoundException, InsufficientCashException;

        CommittedTransfer lookupCommittedTransfer(WalletOperationId reservationId) throws InvalidReservationException;

        CommittedTransfer commit(final WalletOperationId reservationId) throws InvalidReservationException;

        WalletOperationId release(final WalletId walletId,
                                  final BigDecimal amount)
            throws WalletIdNotFoundException, InsufficientLiquidityException, CashBalanceLimitExceededException;

        /** Use only confirmed reservation details from the wallet domain. */
        default CommittedTransfer commitReserved(final ReservedTransfer reservation)
            throws InvalidReservationException {

            return this.commit(reservation.reservationId());
        }

        WalletOperationId newReservationId();

        void reserve(final ReservedTransfer reservation, final String userData1,
                     final String userData2, final String userData3)
            throws InsufficientLiquidityException, WalletIdNotFoundException;

        default WalletOperationId reserve(final WalletId source, final WalletId destination,
                                          final BigDecimal amount, final String userData1,
                                          final String userData2, final String userData3)
            throws InsufficientLiquidityException, WalletIdNotFoundException {

            final var reservation = new ReservedTransfer(this.newReservationId(), source, destination, amount);

            this.reserve(reservation, userData1, userData2, userData3);

            return reservation.reservationId();
        }
    }

    record ReservedTransfer(WalletOperationId reservationId, WalletId source, WalletId destination,
                            BigDecimal amount) {

        public ReservedTransfer {

            if (source.equals(destination)) {
                throw new IllegalArgumentException("Transfer wallets must be distinct.");
            }

            amount = WalletAmount.normalize(amount);
        }
    }

    record WalletOperationId(BigInteger id) { }

    record CommittedTransfer(WalletOperationId reservationId, WalletId source, WalletId destination,
                             BigDecimal amount, Instant actionAt) { }

    record CashReceipt(WalletOperationId walletOperationId,
                       BigDecimal previousBalance,
                       BigDecimal currentBalance,
                       Instant actionAt) { }

    class InsufficientCashException extends Exception {

        public InsufficientCashException() {
        }

        public InsufficientCashException(final String message, final Throwable cause) {

            super(message, cause);
        }

    }

    class InvalidReservationException extends Exception {

        public InvalidReservationException() {
        }

        public InvalidReservationException(final String message, final Throwable cause) {

            super(message, cause);
        }

    }

    class DuplicateWalletIdException extends Exception {

    }

    class InsufficientLiquidityException extends Exception {

        public InsufficientLiquidityException() {
        }

        public InsufficientLiquidityException(final String message, final Throwable cause) {

            super(message, cause);
        }

    }

    class WalletIdNotFoundException extends Exception {

        public WalletIdNotFoundException() {
        }

        public WalletIdNotFoundException(final String message, final Throwable cause) {

            super(message, cause);
        }

    }

    class CashBalanceLimitExceededException extends Exception {

        public CashBalanceLimitExceededException(final String message, final Throwable cause) {

            super(message, cause);
        }

    }

}
