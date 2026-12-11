package org.mojave.core.wallet.engine.mysql.operation;

import org.mojave.component.misc.handy.Snowflake;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashBalanceLimitExceededException;
import org.mojave.core.wallet.engine.mysql.component.ErrorResolver;
import org.springframework.dao.DataAccessException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientCashException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientLiquidityException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InvalidReservationException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.CallableStatementCallback;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Objects;

public class LiquidityOperationsHandler implements WalletOperationEngine.LiquidityOperations {

    private static final String SQL_DEPOSIT_CASH = "{call sp_deposit_cash(?, ?, ?, ?, ?, ?)}";

    private final JdbcTemplate jdbcTemplate;

    public LiquidityOperationsHandler(final JdbcTemplate jdbcTemplate) {

        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public CashReceipt deposit(final WalletId walletId,
                               final BigDecimal amount, final String userData1,
                               final String userData2, final String userData3)
        throws WalletIdNotFoundException, CashBalanceLimitExceededException {

        Objects.requireNonNull(walletId);
        Objects.requireNonNull(amount);

        final var walletOperationId = new WalletOperationId(BigInteger.valueOf(Snowflake.get().nextId()));

        try {

            return this.jdbcTemplate.execute(
                SQL_DEPOSIT_CASH, (CallableStatementCallback<CashReceipt>) statement -> {

                    statement.setBigDecimal(1, new BigDecimal(walletOperationId.id()));
                    statement.setLong(2, walletId.getId());
                    statement.setBigDecimal(3, amount);
                    statement.setString(4, userData1);
                    statement.setString(5, userData2);
                    statement.setString(6, userData3);

                    var hasResultSet = statement.execute();

                    while (!hasResultSet && statement.getUpdateCount() != -1) {
                        hasResultSet = statement.getMoreResults();
                    }

                    if (!hasResultSet) {
                        throw new SQLException("Cash deposit procedure did not return a receipt.");
                    }

                    try (final var resultSet = statement.getResultSet()) {

                        if (!resultSet.next()) {
                            throw new SQLException("Cash deposit procedure returned an empty receipt.");
                        }

                        return new CashReceipt(
                            new WalletOperationId(resultSet.getBigDecimal("walletOperationId").toBigIntegerExact()),
                            resultSet.getBigDecimal("previousBalance"),
                            resultSet.getBigDecimal("currentBalance"),
                            Instant.ofEpochSecond(resultSet.getLong("actionAt")));
                    }
                });

        } catch (final DataAccessException exception) {

            final var error = ErrorResolver.resolve(exception);

            switch (error.code()) {
                case ErrorResolver.Codes.WALLET_ID_NOT_FOUND ->
                    throw new WalletIdNotFoundException(error.message(), exception);
                case ErrorResolver.Codes.CASH_BALANCE_LIMIT_EXCEEDED ->
                    throw new CashBalanceLimitExceededException(error.message(), exception);
                default -> throw exception;
            }
        }
    }

    @Override
    public CashReceipt withdraw(final WalletId walletId,
                                final BigDecimal amount, final String userData1,
                                final String userData2, final String userData3)
        throws WalletIdNotFoundException, InsufficientCashException {

        throw new UnsupportedOperationException("Wallet cash withdrawal is not implemented yet.");
    }

    @Override
    public WalletOperationId allocate(final WalletId walletId,
                                      final BigDecimal amount, final String userData1,
                                      final String userData2, final String userData3)
        throws InsufficientCashException {

        throw new UnsupportedOperationException("Wallet liquidity allocation is not implemented yet.");
    }

    @Override
    public void commit(final WalletOperationId reservationId) throws InvalidReservationException {

        throw new UnsupportedOperationException("Wallet liquidity commit is not implemented yet.");
    }

    @Override
    public WalletOperationId release(final WalletId walletId,
                                     final BigDecimal amount) throws InsufficientLiquidityException {

        throw new UnsupportedOperationException("Wallet liquidity release is not implemented yet.");
    }

    @Override
    public WalletOperationId reserve(final WalletId source, final WalletId destination,
                                     final BigDecimal amount,
                                     final String userData1, final String userData2,
                                     final String userData3)
        throws InsufficientLiquidityException, WalletIdNotFoundException {

        throw new UnsupportedOperationException("Wallet liquidity reservation is not implemented yet.");
    }

}
