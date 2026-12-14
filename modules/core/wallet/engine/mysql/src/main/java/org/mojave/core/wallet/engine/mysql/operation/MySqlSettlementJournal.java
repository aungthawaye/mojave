package org.mojave.core.wallet.engine.mysql.operation;

import org.mojave.component.misc.handy.Snowflake;
import org.mojave.core.wallet.contract.engine.SettlementJournal;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementConflictException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementDirection;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.engine.mysql.component.ErrorResolver;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.CallableStatementCallback;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;

final class MySqlSettlementJournal implements SettlementJournal {

    private static final int DEADLOCK = 1213;
    private static final int MAX_ATTEMPTS = 3;

    private static final String PAYABLE = "{call sp_settle_payable(?, ?, ?, ?, ?)}";
    private static final String RECEIVABLE = "{call sp_settle_receivable(?, ?, ?, ?, ?)}";

    private static final String LOOKUP = """
        SELECT settlement_posting_id, previous_window_id, direction, amount, previous_settled_position,
               current_settled_position, event_id, action_at_micros
        FROM mwe_settlement_posting
        WHERE wallet_id = ? AND current_window_id = ?
        """;

    private final JdbcTemplate jdbc;

    MySqlSettlementJournal(final JdbcTemplate jdbc) {

        this.jdbc = jdbc;
    }

    @Override
    public Optional<SettlementReceipt> find(final WalletId walletId, final SettlementWindowId current) {

        final var rows = this.jdbc.query(LOOKUP, (row, index) -> {

            final var operation = new WalletOperationId(row.getBigDecimal("settlement_posting_id").toBigIntegerExact());
            final var previous = new SettlementWindowId(row.getLong("previous_window_id"));
            final var direction = SettlementDirection.valueOf(row.getString("direction"));
            final var micros = row.getLong("action_at_micros");

            return new SettlementReceipt(operation, previous, current, walletId, direction,
                row.getBigDecimal("amount"), row.getBigDecimal("previous_settled_position"),
                row.getBigDecimal("current_settled_position"), row.getLong("event_id"),
                Instant.ofEpochSecond(micros / 1_000_000, micros % 1_000_000 * 1_000));
        }, walletId.getId(), current.getId());

        return rows.stream().findFirst();
    }

    @Override
    public void post(final Posting posting) throws SettlementConflictException {

        final var procedure = posting.direction() == SettlementDirection.PAYABLE ? PAYABLE : RECEIVABLE;
        final var operationId = Snowflake.get().nextId();

        for (var attempt = 1; ; attempt++) {

            try {

                this.executePosting(procedure, operationId, posting);

                return;
            } catch (final DataAccessException exception) {

                // Retry only a confirmed deadlock rollback, keeping the original posting ID.
                if (attempt >= MAX_ATTEMPTS || !(exception.getMostSpecificCause() instanceof SQLException error) ||
                    error.getErrorCode() != DEADLOCK || !"40001".equals(error.getSQLState())) {
                    throw exception;
                }
            }
        }
    }

    private void executePosting(final String procedure, final long operationId, final Posting posting)
        throws SettlementConflictException {

        try {

            this.jdbc.execute(procedure, (CallableStatementCallback<Void>) statement -> {

                statement.setLong(1, operationId);
                statement.setLong(2, posting.walletId().getId());
                statement.setLong(3, posting.previous().settlementWindowId().getId());
                statement.setLong(4, posting.current().settlementWindowId().getId());
                statement.setBigDecimal(5, posting.amount());
                statement.execute();

                return null;
            });
        } catch (final DataAccessException exception) {

            final var error = ErrorResolver.resolve(exception);

            if (error.code() == ErrorResolver.Codes.SETTLEMENT_CONFLICT) {

                final var conflict = new SettlementConflictException(error.message());
                conflict.initCause(exception);

                throw conflict;
            }

            throw exception;
        }
    }
}
