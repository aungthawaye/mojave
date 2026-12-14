package org.mojave.core.wallet.engine.mysql.operation;

import org.junit.jupiter.api.Test;
import org.mojave.core.wallet.contract.engine.SettlementJournal.Posting;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementDirection;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.jdbc.core.CallableStatementCallback;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MySqlSettlementJournalTest {

    private static final Posting PAYABLE = new Posting(null, null, null, SettlementDirection.PAYABLE, null, null);

    @Test
    void retriesConfirmedDeadlocksOnly() throws Exception {

        final var transientFailure = new FailingJdbc(1213, 1);
        final var persistentFailure = new FailingJdbc(1213, 4);
        final var timeout = new FailingJdbc(1205, 1);

        new MySqlSettlementJournal(transientFailure).post(PAYABLE);
        assertThrows(CannotAcquireLockException.class, () -> new MySqlSettlementJournal(persistentFailure).post(PAYABLE));
        assertThrows(CannotAcquireLockException.class, () -> new MySqlSettlementJournal(timeout).post(PAYABLE));

        assertEquals(2, transientFailure.attempts);
        assertEquals(3, persistentFailure.attempts);
        assertEquals(1, timeout.attempts);
    }

    private static final class FailingJdbc extends JdbcTemplate {

        private final int code;
        private final int failures;
        private int attempts;

        private FailingJdbc(final int code, final int failures) {

            this.code = code;
            this.failures = failures;
        }

        @Override
        public <T> T execute(final String sql, final CallableStatementCallback<T> action) {

            if (++this.attempts <= this.failures) {
                throw new CannotAcquireLockException(sql, new SQLException("Simulated lock failure", "40001", this.code));
            }

            return null;
        }
    }
}
