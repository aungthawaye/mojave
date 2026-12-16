package org.mojave.core.wallet.engine.mysql.operation;

import org.mojave.core.wallet.contract.command.position.CutoffId;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CutoffReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CutoffPositionReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.PositionOperations;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletBalance;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.scheme.rule.constant.CurrencyDecimal;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;

public final class PositionOperationsHandler implements PositionOperations {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(CurrencyDecimal.SCALE);

    private static final String CURRENT = """
        SELECT cash, liquidity, reserved, position
        FROM mwe_wallet WHERE wallet_id = ?
        """;

    private static final String HISTORICAL = """
        SELECT cash, liquidity, reserved, position
        FROM mwe_wallet_history
        WHERE wallet_id = ? AND event_id <= ?
        ORDER BY event_id DESC LIMIT 1
        """;

    private static final String FIRST_EVENT = """
        SELECT (SELECT MIN(h.event_id) FROM mwe_wallet_history h WHERE h.wallet_id = w.wallet_id)
        FROM mwe_wallet w WHERE w.wallet_id = ?
        """;

    private final JdbcTemplate jdbc;

    public PositionOperationsHandler(final JdbcTemplate jdbc) {

        this.jdbc = jdbc;
    }

    @Override
    public CutoffReceipt cutoff(final CutoffId cutoffId) {

        return this.jdbc.query("CALL sp_cutoff_positions(?)", rows -> {

            if (!rows.next()) {
                throw new IllegalStateException("Missing cutoff header.");
            }

            final var previous = rows.getObject("previous_cutoff_id", Long.class);
            final var timestamp = rows.getLong("engine_timestamp");
            final var payable = rows.getBigDecimal("total_payable");
            final var receivable = rows.getBigDecimal("total_receivable");
            final var count = rows.getInt("wallet_count");
            final var positions = new ArrayList<CutoffPositionReceipt>();

            do {

                final var wallet = rows.getLong("wallet_id");

                if (!rows.wasNull()) {
                    positions.add(new CutoffPositionReceipt(new WalletId(wallet),
                        rows.getBigDecimal("opening_position"), rows.getBigDecimal("closing_position"),
                        rows.getBigDecimal("payable"), rows.getBigDecimal("receivable")));
                }
            } while (rows.next());

            if (positions.size() != count) {
                throw new IllegalStateException("Incomplete engine cutoff " + cutoffId);
            }

            final var cutoffAt = Instant.ofEpochSecond(timestamp / 1_000_000, timestamp % 1_000_000 * 1_000);

            return new CutoffReceipt(cutoffId, previous == null ? null : new CutoffId(previous),
                timestamp, cutoffAt, payable, receivable, positions);
        }, cutoffId.getId());
    }

    @Override
    public WalletBalance balance(final WalletId walletId) throws WalletIdNotFoundException {

        final var rows = this.jdbc.query(CURRENT, (row, index) -> read(row, walletId, 0), walletId.getId());

        if (rows.isEmpty()) {
            throw new WalletIdNotFoundException();
        }

        return rows.getFirst();
    }

    @Override
    public WalletBalance snapshot(final WalletId walletId, final long timestamp) throws WalletIdNotFoundException {

        if (timestamp <= 0) {
            throw new IllegalArgumentException("Wallet event timestamp must be positive.");
        }

        final var rows = this.jdbc.query(HISTORICAL,
            (row, index) -> read(row, walletId, timestamp), walletId.getId(), timestamp);

        if (!rows.isEmpty()) {
            return rows.getFirst();
        }

        final var first = this.jdbc.queryForList(FIRST_EVENT, Long.class, walletId.getId());

        if (first.isEmpty()) {
            throw new WalletIdNotFoundException();
        }

        if (first.getFirst() == null || first.getFirst() <= timestamp) {
            throw new IllegalStateException("Missing wallet history for " + walletId);
        }

        return new WalletBalance(walletId, ZERO, ZERO, ZERO, ZERO, timestamp);
    }

    private static WalletBalance read(final ResultSet row, final WalletId id, final long timestamp)
        throws SQLException {

        // Outgoing transfers increase the stored counter and decrease the public position.
        return new WalletBalance(id, row.getBigDecimal("cash"), row.getBigDecimal("liquidity"),
            row.getBigDecimal("reserved"), row.getBigDecimal("position").negate(), timestamp);
    }
}
