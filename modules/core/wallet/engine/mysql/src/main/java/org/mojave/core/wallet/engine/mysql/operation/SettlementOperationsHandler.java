package org.mojave.core.wallet.engine.mysql.operation;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine.PositionOperations;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoff;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoffNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.contract.engine.WindowSettlementOperations;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.springframework.jdbc.core.CallableStatementCallback;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigInteger;
import java.time.Instant;

public final class SettlementOperationsHandler extends WindowSettlementOperations {

    private static final String CREATE = "{call sp_create_settlement_cutoff(?)}";

    private static final String LOOKUP = """
        SELECT event_id, action_at_micros FROM mwe_wallet_event WHERE settlement_window_id = ?
        """;

    private final JdbcTemplate jdbc;

    public SettlementOperationsHandler(final JdbcTemplate jdbc, final PositionOperations positions) {

        super(positions, new MySqlSettlementJournal(jdbc));

        this.jdbc = jdbc;
    }

    @Override
    public SettlementCutoff cutoff(final SettlementWindowId windowId) {

        this.jdbc.execute(CREATE, (CallableStatementCallback<Void>) statement -> {

            statement.setLong(1, windowId.getId());
            statement.execute();

            return null;
        });

        try {
            return this.lookupCutoff(windowId);
        } catch (final SettlementCutoffNotFoundException exception) {
            throw new IllegalStateException("Missing committed cutoff for window " + windowId, exception);
        }
    }

    @Override
    public SettlementCutoff lookupCutoff(final SettlementWindowId windowId) throws SettlementCutoffNotFoundException {

        final var markers = this.jdbc.query(LOOKUP, (row, index) -> {

            final var event = row.getLong("event_id");
            final var micros = row.getLong("action_at_micros");
            final var actionAt = Instant.ofEpochSecond(micros / 1_000_000, micros % 1_000_000 * 1_000);

            return new SettlementCutoff(windowId, new WalletOperationId(BigInteger.valueOf(event)), event, actionAt);
        }, windowId.getId());

        if (markers.isEmpty()) {
            throw new SettlementCutoffNotFoundException(windowId);
        }

        return markers.getFirst();
    }
}
