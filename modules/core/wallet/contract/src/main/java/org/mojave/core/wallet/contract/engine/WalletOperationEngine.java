package org.mojave.core.wallet.contract.engine;

import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.util.Collection;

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

    SettlementOperations settlement();

    interface PositionOperations {

        WalletBalance balance(WalletId walletId) throws WalletIdNotFoundException;

        WalletBalance snapshot(WalletId walletId, long timestamp) throws WalletIdNotFoundException;

        default BigDecimal positionAt(final WalletId walletId, final long timestamp)
            throws WalletIdNotFoundException {

            return this.snapshot(walletId, timestamp).position();
        }
    }

    interface SettlementOperations {

        SettlementCutoff cutoff(SettlementWindowId windowId);

        SettlementCutoff lookupCutoff(SettlementWindowId windowId) throws SettlementCutoffNotFoundException;

        SettlementPosition calculate(WalletId walletId, SettlementWindowId previousWindowId,
                                     SettlementWindowId currentWindowId)
            throws WalletIdNotFoundException, SettlementCutoffNotFoundException;

        SettlementReceipt settlePayable(WalletId walletId, SettlementWindowId previousWindowId,
                                        SettlementWindowId currentWindowId, BigDecimal amount)
            throws WalletIdNotFoundException, SettlementCutoffNotFoundException, SettlementAmountMismatchException,
                   SettlementDirectionMismatchException, SettlementConflictException;

        SettlementReceipt settleReceivable(WalletId walletId, SettlementWindowId previousWindowId,
                                           SettlementWindowId currentWindowId, BigDecimal amount)
            throws WalletIdNotFoundException, SettlementCutoffNotFoundException, SettlementAmountMismatchException,
                   SettlementDirectionMismatchException, SettlementConflictException;

        SettlementReceipt lookupSettlement(WalletId walletId, SettlementWindowId currentWindowId)
            throws SettlementNotFoundException, SettlementConflictException;

        SettlementReconciliation reconcile(SettlementWindowId previousWindowId, SettlementWindowId currentWindowId,
                                           Collection<WalletId> walletIds)
            throws WalletIdNotFoundException, SettlementCutoffNotFoundException, SettlementConflictException;
    }

    enum SettlementDirection {
        PAYABLE, RECEIVABLE
    }

    record SettlementReceipt(WalletOperationId walletOperationId, SettlementWindowId previousWindowId,
                             SettlementWindowId currentWindowId, WalletId walletId, SettlementDirection direction,
                             BigDecimal amount, BigDecimal previousSettledPosition, BigDecimal currentSettledPosition,
                             long timestamp, Instant actionAt) { }

    /** Reconciliation covers only the caller-supplied wallet population. */
    record SettlementReconciliation(SettlementWindowId previousWindowId, SettlementWindowId currentWindowId,
                                    BigDecimal totalPayable, BigDecimal totalReceivable,
                                    BigDecimal settledPayable, BigDecimal settledReceivable,
                                    int expectedPostingCount, int completedPostingCount) {

        public BigDecimal hubSettlementMovement() {

            return this.settledReceivable.subtract(this.settledPayable);
        }

        public boolean reconciled() {

            return this.expectedPostingCount == this.completedPostingCount &&
                this.totalPayable.compareTo(this.totalReceivable) == 0 &&
                this.totalPayable.compareTo(this.settledPayable) == 0 &&
                this.totalReceivable.compareTo(this.settledReceivable) == 0;
        }
    }

    class SettlementAmountMismatchException extends Exception {

        public SettlementAmountMismatchException(final BigDecimal expected, final BigDecimal actual) {

            super("Expected settlement amount " + expected + " but received " + actual);
        }
    }

    class SettlementDirectionMismatchException extends Exception {

        public SettlementDirectionMismatchException(final SettlementDirection requested, final BigDecimal net) {

            super("Cannot settle " + requested + " for net position " + net);
        }
    }

    class SettlementConflictException extends Exception {

        public SettlementConflictException(final String message) {

            super(message);
        }
    }

    class SettlementNotFoundException extends Exception {

        public SettlementNotFoundException(final WalletId walletId, final SettlementWindowId windowId) {

            super("No settlement for wallet " + walletId + " in window " + windowId);
        }
    }

    /** Timestamp is the requested engine boundary for a snapshot and zero for a live read. */
    record WalletBalance(WalletId walletId, BigDecimal cash, BigDecimal liquidity, BigDecimal reserved,
                         BigDecimal position, BigDecimal settledPosition, long timestamp) {

        public WalletBalance {

            if (cash.signum() < 0 || reserved.signum() < 0 || liquidity.compareTo(reserved) < 0) {
                throw new IllegalStateException("Invalid wallet balances for " + walletId);
            }
        }

        public BigDecimal availableLiquidity() {

            return this.liquidity.subtract(this.reserved);
        }

        public BigDecimal openPosition() {

            return this.position.add(this.settledPosition);
        }

        public BigDecimal payable() {

            return this.openPosition().negate().max(BigDecimal.ZERO.setScale(this.position.scale()));
        }

        public BigDecimal receivable() {

            return this.openPosition().max(BigDecimal.ZERO.setScale(this.position.scale()));
        }
    }

    /** Timestamp is an engine-local ordering key. Use actionAt for wall-clock reporting. */
    record SettlementCutoff(SettlementWindowId settlementWindowId, WalletOperationId walletOperationId,
                            long timestamp, Instant actionAt) { }

    record SettlementPosition(WalletId walletId, SettlementWindowId settlementWindowId,
                              BigDecimal openingPosition, BigDecimal closingPosition) {

        public BigDecimal netPosition() {

            return this.closingPosition.subtract(this.openingPosition);
        }

        public BigDecimal payable() {

            return this.netPosition().negate().max(BigDecimal.ZERO.setScale(this.closingPosition.scale()));
        }

        public BigDecimal receivable() {

            return this.netPosition().max(BigDecimal.ZERO.setScale(this.closingPosition.scale()));
        }
    }

    class SettlementCutoffNotFoundException extends Exception {

        public SettlementCutoffNotFoundException(final SettlementWindowId windowId) {

            super("No wallet cutoff for settlement window " + windowId);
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

        void commit(final WalletOperationId reservationId) throws InvalidReservationException;

        WalletOperationId release(final WalletId walletId,
                                  final BigDecimal amount)
            throws WalletIdNotFoundException, InsufficientLiquidityException, CashBalanceLimitExceededException;

        WalletOperationId reserve(final WalletId source, final WalletId destination,
                                  final BigDecimal amount,
                                  final String userData1, final String userData2,
                                  final String userData3)
            throws InsufficientLiquidityException, WalletIdNotFoundException;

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
