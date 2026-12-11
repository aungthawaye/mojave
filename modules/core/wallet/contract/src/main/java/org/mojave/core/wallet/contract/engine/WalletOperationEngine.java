package org.mojave.core.wallet.contract.engine;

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
            throws InsufficientCashException;

        void commit(final WalletOperationId reservationId) throws InvalidReservationException;

        WalletOperationId release(final WalletId walletId,
                                  final BigDecimal amount) throws InsufficientLiquidityException;

        WalletOperationId reserve(final WalletId source, final WalletId destination,
                                  final BigDecimal amount,
                                  final String userData1, final String userData2,
                                  final String userData3)
            throws InsufficientLiquidityException, WalletIdNotFoundException;

    }

    record WalletOperationId(BigInteger id) { }

    record CashReceipt(WalletOperationId walletOperationId,
                       BigDecimal previousBalance,
                       BigDecimal currentBalance,
                       Instant actionAt) { }

    class InsufficientCashException extends Exception {

    }

    class InvalidReservationException extends Exception {

    }

    class DuplicateWalletIdException extends Exception {

    }

    class InsufficientLiquidityException extends Exception {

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
