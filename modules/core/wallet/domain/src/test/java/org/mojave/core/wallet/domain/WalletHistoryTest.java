package org.mojave.core.wallet.domain;

import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mojave.core.wallet.contract.command.transfer.CommitTransferCommand;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CommittedTransfer;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InvalidReservationException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.domain.command.transfer.CommitTransferCommandHandler;
import org.mojave.core.wallet.domain.component.WalletHistoryRecorder;
import org.mojave.core.wallet.domain.model.PositionHistory;
import org.mojave.core.wallet.domain.model.WalletSettlement;
import org.mojave.core.wallet.domain.model.WalletSettlementCutoff;
import org.mojave.core.wallet.domain.repository.PositionHistoryRepository;
import org.mojave.core.wallet.domain.repository.WalletSettlementCutoffRepository;
import org.mojave.core.wallet.domain.repository.WalletSettlementRepository;
import org.mojave.core.wallet.engine.mysql.MySqlWalletOperationEngine;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.wallet.WalletUpdateId;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.DriverManager;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WalletHistoryTest {

    private static final WalletId SOURCE = new WalletId(9011);
    private static final WalletId DESTINATION = new WalletId(9012);
    private static final BigDecimal AMOUNT = new BigDecimal("12.3456");

    @Test
    void positionChangesAreBalanced() {

        final var id = new WalletOperationId(BigInteger.ONE.shiftLeft(125));
        final var now = Instant.now();
        final var entry = new PositionHistory(new CommittedTransfer(id, SOURCE, DESTINATION, AMOUNT, now));

        assertEquals(id.id(), entry.getId().getId());
        assertEquals(now, entry.getActionAt());
        assertEquals(AMOUNT.negate(), entry.changeFor(SOURCE));
        assertEquals(AMOUNT, entry.changeFor(DESTINATION));
        assertThrows(IllegalArgumentException.class, () -> entry.changeFor(new WalletId(9013)));
        assertThrows(IllegalArgumentException.class,
            () -> new PositionHistory(new CommittedTransfer(id, SOURCE, SOURCE, AMOUNT, now)));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "WALLET_HISTORY_TEST_PORT", matches = "[0-9]+")
    void replaysDurableReceiptsAcrossPersistenceContexts() throws Exception {

        final var prefix = "jdbc:mysql://127.0.0.1:" + System.getenv("WALLET_HISTORY_TEST_PORT");
        final var options = "?allowPublicKeyRetrieval=true&sslMode=DISABLED";
        final var password = System.getenv("WALLET_TEST_MYSQL_PASSWORD");
        final var url = prefix + "/wallet_history_test" + options;
        final var settings = new MySqlWalletOperationEngine.WalletDbSettings(
            new MySqlWalletOperationEngine.WalletDbSettings.Connection(
                prefix + "/wallet_history_engine_test" + options, "root", password, 30_000, 5_000, 1_800_000, 600_000, 300_000),
            new MySqlWalletOperationEngine.WalletDbSettings.Pool("history-test", 1, 3));

        WalletFlyway.migrate(url, "root", password);

        try (final var connection = DriverManager.getConnection(url, "root", password);
             final var statement = connection.createStatement()) {

            statement.execute("""
                INSERT INTO wlt_wallet (wallet_id, wallet_owner_id, currency, tag, name)
                VALUES (9011, 9011, 'USD', 'TEST', 'Source'), (9012, 9012, 'USD', 'TEST', 'Destination')
                """);
        }

        final var configuration = new Configuration()
            .setProperty("hibernate.connection.url", url)
            .setProperty("hibernate.connection.username", "root")
            .setProperty("hibernate.connection.password", password)
            .addAnnotatedClass(PositionHistory.class)
            .addAnnotatedClass(WalletSettlementCutoff.class)
            .addAnnotatedClass(WalletSettlement.class);

        try (final var engine = new MySqlWalletOperationEngine(settings);
             final var factory = configuration.buildSessionFactory();
             final var session = factory.openSession()) {

            final var repositories = new JpaRepositoryFactory(session);
            final var positions = repositories.getRepository(PositionHistoryRepository.class);
            final var cutoffs = repositories.getRepository(WalletSettlementCutoffRepository.class);
            final var settlements = repositories.getRepository(WalletSettlementRepository.class);
            final var recorder = new WalletHistoryRecorder(engine, positions, cutoffs, settlements);
            final var opening = new SettlementWindowId(9011);
            final var closing = new SettlementWindowId(9012);

            engine.account().create(SOURCE, null, null, null);
            engine.account().create(DESTINATION, null, null, null);
            engine.liquidity().deposit(SOURCE, AMOUNT, null, null, null);
            engine.liquidity().allocate(SOURCE, AMOUNT, null, null, null);
            engine.settlement().cutoff(opening);

            final var id = engine.liquidity().reserve(SOURCE, DESTINATION, AMOUNT, null, null, null);

            session.beginTransaction();
            assertThrows(InvalidReservationException.class, () -> recorder.recordTransfer(id));
            assertEquals(0, positions.count());

            engine.liquidity().commit(id);
            recorder.recordTransfer(id);
            assertEquals(1, positions.count());
            session.getTransaction().rollback();
            session.clear();

            assertEquals(0, positions.count());

            engine.settlement().cutoff(closing);
            engine.settlement().settlePayable(SOURCE, opening, closing, AMOUNT);
            engine.settlement().settleReceivable(DESTINATION, opening, closing, AMOUNT);

            for (var attempt = 0; attempt < 2; attempt++) {

                session.beginTransaction();
                recorder.recordTransfer(id);
                recorder.recordSettlement(SOURCE, closing);
                recorder.recordSettlement(DESTINATION, closing);
                session.getTransaction().commit();
                session.clear();
            }

            assertEquals(1, positions.count());
            assertEquals(2, cutoffs.count());
            assertEquals(2, settlements.count());

            final var page = PageRequest.of(0, 10);
            final var debit = positions.findByWalletId(SOURCE, page).getContent().getFirst();
            final var credit = positions.findByWalletId(DESTINATION, page).getContent().getFirst();

            assertEquals(AMOUNT.negate(), debit.changeFor(SOURCE));
            assertEquals(AMOUNT, credit.changeFor(DESTINATION));
            assertEquals(AMOUNT, settlements.findByWalletIdAndCurrentWindowId(SOURCE, closing)
                .orElseThrow().getCurrentSettledPosition());
        }
    }
}
