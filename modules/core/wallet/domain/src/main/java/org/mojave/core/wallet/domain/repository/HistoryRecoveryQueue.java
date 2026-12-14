package org.mojave.core.wallet.domain.repository;

import org.mojave.component.jpa.routing.RoutingDataSource;
import org.mojave.component.jpa.routing.annotation.Write;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Repository
@Transactional(propagation = Propagation.REQUIRES_NEW)
public class HistoryRecoveryQueue {

    private final JdbcTemplate jdbc;

    public HistoryRecoveryQueue(final RoutingDataSource dataSource) {

        this.jdbc = new JdbcTemplate(dataSource);
    }

    @Write
    public String transfer(final WalletOperationId reservation) {

        final var id = UUID.randomUUID().toString();
        this.jdbc.update("""
            INSERT INTO wlt_history_recovery (attempt_id, reservation_id, retry_at)
            VALUES (?, ?, UNIX_TIMESTAMP() + 30)
            """, id, new BigDecimal(reservation.id()));

        return id;
    }

    @Write
    public String cutoff(final SettlementWindowId window) {

        final var id = UUID.randomUUID().toString();
        this.jdbc.update("""
            INSERT INTO wlt_history_recovery (attempt_id, window_id, retry_at)
            VALUES (?, ?, UNIX_TIMESTAMP() + 30)
            """, id, window.getId());

        return id;
    }

    @Write
    public String settlement(final WalletId wallet, final SettlementWindowId window) {

        final var id = UUID.randomUUID().toString();
        this.jdbc.update("""
            INSERT INTO wlt_history_recovery (attempt_id, wallet_id, window_id, retry_at)
            VALUES (?, ?, ?, UNIX_TIMESTAMP() + 30)
            """, id, wallet.getId(), window.getId());

        return id;
    }

    @Write
    public void complete(final String id) {

        this.jdbc.update("DELETE FROM wlt_history_recovery WHERE attempt_id = ?", id);
    }

    @Write
    public List<Attempt> claim() {

        final var attempts = this.jdbc.query("""
            SELECT attempt_id, reservation_id, wallet_id, window_id FROM wlt_history_recovery
            WHERE retry_at <= UNIX_TIMESTAMP() ORDER BY retry_at, attempt_id LIMIT 50 FOR UPDATE SKIP LOCKED
            """, (row, index) -> {

            final var reservation = row.getBigDecimal("reservation_id");
            final var wallet = row.getObject("wallet_id", Long.class);
            final var window = row.getObject("window_id", Long.class);

            return new Attempt(row.getString("attempt_id"),
                reservation == null ? null : new WalletOperationId(reservation.toBigIntegerExact()),
                wallet == null ? null : new WalletId(wallet),
                window == null ? null : new SettlementWindowId(window));
        });

        for (final var attempt : attempts) {

            this.jdbc.update("""
                UPDATE wlt_history_recovery
                SET retry_at = UNIX_TIMESTAMP() + LEAST(3600, 60 * POW(2, LEAST(attempts, 6))),
                    attempts = attempts + 1
                WHERE attempt_id = ?
                """, attempt.id());
        }

        return attempts;
    }

    public record Attempt(String id, WalletOperationId reservation, WalletId wallet, SettlementWindowId window) { }
}
