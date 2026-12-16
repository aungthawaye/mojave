package org.mojave.core.wallet.engine.mysql.operation;

import org.mojave.component.misc.handy.Snowflake;
import org.mojave.core.wallet.contract.engine.WalletAmount;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashBalanceLimitExceededException;
import org.mojave.core.wallet.engine.mysql.component.ErrorResolver;
import org.springframework.dao.DataAccessException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CommittedTransfer;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientCashException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientLiquidityException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InvalidReservationException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.ReservedTransfer;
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

    private static final String SQL_DEPOSIT_CASH = "{call sp_deposit_cash(?, ?, ?)}";

    private static final String SQL_WITHDRAW_CASH = "{call sp_withdraw_cash(?, ?, ?)}";

    private static final String SQL_RESERVE_TRANSFER = "{call sp_reserve_transfer(?, ?, ?, ?)}";

    private static final String SQL_COMMIT_TRANSFER = "{call sp_commit_transfer(?)}";

    private static final String SQL_ALLOCATE_LIQUIDITY = "{call sp_allocate_liquidity(?, ?)}";

    private static final String SQL_RELEASE_LIQUIDITY = "{call sp_release_liquidity(?, ?)}";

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
        final var normalized = WalletAmount.normalize(amount);

        final var walletOperationId = new WalletOperationId(BigInteger.valueOf(Snowflake.get().nextId()));

        try {

            return this.jdbcTemplate.execute(
                SQL_DEPOSIT_CASH, (CallableStatementCallback<CashReceipt>) statement -> {

                    statement.setBigDecimal(1, new BigDecimal(walletOperationId.id()));
                    statement.setLong(2, walletId.getId());
                    statement.setBigDecimal(3, normalized);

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
                            new WalletOperationId(resultSet.getBigDecimal("wallet_operation_id").toBigIntegerExact()),
                            resultSet.getBigDecimal("previous_balance"),
                            resultSet.getBigDecimal("current_balance"),
                            Instant.ofEpochSecond(resultSet.getLong("action_at")));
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

        Objects.requireNonNull(walletId);
        final var normalized = WalletAmount.normalize(amount);

        final var walletOperationId = new WalletOperationId(BigInteger.valueOf(Snowflake.get().nextId()));

        try {

            return this.jdbcTemplate.execute(
                SQL_WITHDRAW_CASH, (CallableStatementCallback<CashReceipt>) statement -> {

                    statement.setBigDecimal(1, new BigDecimal(walletOperationId.id()));
                    statement.setLong(2, walletId.getId());
                    statement.setBigDecimal(3, normalized);

                    var hasResultSet = statement.execute();

                    while (!hasResultSet && statement.getUpdateCount() != -1) {
                        hasResultSet = statement.getMoreResults();
                    }

                    if (!hasResultSet) {
                        throw new SQLException("Cash withdrawal procedure did not return a receipt.");
                    }

                    try (final var resultSet = statement.getResultSet()) {

                        if (!resultSet.next()) {
                            throw new SQLException("Cash withdrawal procedure returned an empty receipt.");
                        }

                        return new CashReceipt(
                            new WalletOperationId(resultSet.getBigDecimal("wallet_operation_id").toBigIntegerExact()),
                            resultSet.getBigDecimal("previous_balance"),
                            resultSet.getBigDecimal("current_balance"),
                            Instant.ofEpochSecond(resultSet.getLong("action_at")));
                    }
                });

        } catch (final DataAccessException exception) {

            final var error = ErrorResolver.resolve(exception);

            switch (error.code()) {
                case ErrorResolver.Codes.WALLET_ID_NOT_FOUND ->
                    throw new WalletIdNotFoundException(error.message(), exception);
                case ErrorResolver.Codes.INSUFFICIENT_CASH ->
                    throw new InsufficientCashException(error.message(), exception);
                default -> throw exception;
            }
        }
    }

    @Override
    public WalletOperationId allocate(final WalletId walletId,
                                      final BigDecimal amount, final String userData1,
                                      final String userData2, final String userData3)
        throws WalletIdNotFoundException, InsufficientCashException {

        try {

            return this.executeLiquidityChange(SQL_ALLOCATE_LIQUIDITY, walletId, amount);

        } catch (final DataAccessException exception) {

            final var error = ErrorResolver.resolve(exception);

            switch (error.code()) {
                case ErrorResolver.Codes.WALLET_ID_NOT_FOUND ->
                    throw new WalletIdNotFoundException(error.message(), exception);
                case ErrorResolver.Codes.INSUFFICIENT_CASH ->
                    throw new InsufficientCashException(error.message(), exception);
                default -> throw exception;
            }
        }
    }

    @Override
    public CommittedTransfer lookupCommittedTransfer(final WalletOperationId reservationId)
        throws InvalidReservationException {

        if (reservationId == null || reservationId.id() == null || reservationId.id().bitLength() > 63) {
            throw new InvalidReservationException();
        }

        final var transfers = this.jdbcTemplate.query("""
            SELECT source_wallet_id, destination_wallet_id, amount, committed_at
            FROM mwe_transfer_reservation
            WHERE reservation_id = ? AND committed_at IS NOT NULL
            """, (row, index) -> new CommittedTransfer(
                reservationId, new WalletId(row.getLong("source_wallet_id")),
                new WalletId(row.getLong("destination_wallet_id")), row.getBigDecimal("amount"),
                Instant.ofEpochSecond(row.getLong("committed_at"))), reservationId.id().longValueExact());

        if (transfers.isEmpty()) {
            throw new InvalidReservationException();
        }

        return transfers.getFirst();
    }

    @Override
    public CommittedTransfer commit(final WalletOperationId reservationId) throws InvalidReservationException {

        if (reservationId == null || reservationId.id() == null || reservationId.id().bitLength() > 63) {
            throw new InvalidReservationException();
        }

        try {

            return this.jdbcTemplate.execute(
                SQL_COMMIT_TRANSFER, (CallableStatementCallback<CommittedTransfer>) statement -> {

                    statement.setLong(1, reservationId.id().longValueExact());

                    var hasResultSet = statement.execute();

                    while (!hasResultSet && statement.getUpdateCount() != -1) {
                        hasResultSet = statement.getMoreResults();
                    }

                    if (!hasResultSet) {
                        throw new SQLException("Commit procedure did not return a receipt.");
                    }

                    try (final var row = statement.getResultSet()) {

                        if (!row.next()) {
                            throw new SQLException("Commit procedure returned an empty receipt.");
                        }

                        return new CommittedTransfer(
                            reservationId, new WalletId(row.getLong("source_wallet_id")),
                            new WalletId(row.getLong("destination_wallet_id")), row.getBigDecimal("amount"),
                            Instant.ofEpochSecond(row.getLong("committed_at")));
                    }
                });

        } catch (final DataAccessException exception) {

            final var error = ErrorResolver.resolve(exception);

            if (error.code() == ErrorResolver.Codes.INVALID_RESERVATION) {
                throw new InvalidReservationException(error.message(), exception);
            }

            throw exception;
        }
    }

    @Override
    public WalletOperationId release(final WalletId walletId,
                                     final BigDecimal amount)
        throws WalletIdNotFoundException, InsufficientLiquidityException, CashBalanceLimitExceededException {

        try {

            return this.executeLiquidityChange(SQL_RELEASE_LIQUIDITY, walletId, amount);

        } catch (final DataAccessException exception) {

            final var error = ErrorResolver.resolve(exception);

            switch (error.code()) {
                case ErrorResolver.Codes.WALLET_ID_NOT_FOUND ->
                    throw new WalletIdNotFoundException(error.message(), exception);
                case ErrorResolver.Codes.CASH_BALANCE_LIMIT_EXCEEDED ->
                    throw new CashBalanceLimitExceededException(error.message(), exception);
                case ErrorResolver.Codes.INSUFFICIENT_LIQUIDITY ->
                    throw new InsufficientLiquidityException(error.message(), exception);
                default -> throw exception;
            }
        }
    }

    @Override
    public WalletOperationId newReservationId() {

        return new WalletOperationId(BigInteger.valueOf(Snowflake.get().nextId()));
    }

    @Override
    public void reserve(final ReservedTransfer reservation, final String userData1,
                        final String userData2, final String userData3)
        throws InsufficientLiquidityException, WalletIdNotFoundException {

        try {

            this.jdbcTemplate.execute(
                SQL_RESERVE_TRANSFER, (CallableStatementCallback<Void>) statement -> {

                    statement.setLong(1, reservation.reservationId().id().longValueExact());
                    statement.setLong(2, reservation.source().getId());
                    statement.setLong(3, reservation.destination().getId());
                    statement.setBigDecimal(4, reservation.amount());

                    statement.execute();

                    return null;
                });

        } catch (final DataAccessException exception) {

            final var error = ErrorResolver.resolve(exception);

            switch (error.code()) {
                case ErrorResolver.Codes.INSUFFICIENT_LIQUIDITY ->
                    throw new InsufficientLiquidityException(error.message(), exception);
                case ErrorResolver.Codes.WALLET_ID_NOT_FOUND ->
                    throw new WalletIdNotFoundException(error.message(), exception);
                default -> throw exception;
            }
        }
    }

    private WalletOperationId executeLiquidityChange(final String sql, final WalletId walletId,
                                                     final BigDecimal amount) {

        final var normalized = WalletAmount.normalize(amount);
        final var operationId = new WalletOperationId(BigInteger.valueOf(Snowflake.get().nextId()));

        this.jdbcTemplate.execute(sql, (CallableStatementCallback<Void>) statement -> {

            statement.setLong(1, walletId.getId());
            statement.setBigDecimal(2, normalized);
            statement.execute();

            return null;
        });

        return operationId;
    }

}
