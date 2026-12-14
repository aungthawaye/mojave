package org.mojave.core.wallet.intercom.replier;

import org.mojave.core.wallet.contract.command.settlement.CreateSettlementCutoffCommand;
import org.mojave.core.wallet.domain.command.settlement.CreateSettlementCutoffCommandHandler;
import org.mojave.core.wallet.intercom.requestor.command.settlement.CreateSettlementCutoffCommandRequestor;
import org.mojave.core.wallet.intercom.replier.command.settlement.CreateSettlementCutoffCommandReplier;
import org.mojave.core.wallet.contract.command.settlement.SettlePayableCommand;
import org.mojave.core.wallet.domain.command.settlement.SettlePayableCommandHandler;
import org.mojave.core.wallet.intercom.requestor.command.settlement.SettlePayableCommandRequestor;
import org.mojave.core.wallet.intercom.replier.command.settlement.SettlePayableCommandReplier;
import org.mojave.core.wallet.contract.command.settlement.SettleReceivableCommand;
import org.mojave.core.wallet.domain.command.settlement.SettleReceivableCommandHandler;
import org.mojave.core.wallet.intercom.requestor.command.settlement.SettleReceivableCommandRequestor;
import org.mojave.core.wallet.intercom.replier.command.settlement.SettleReceivableCommandReplier;
import org.mojave.core.wallet.contract.query.position.WalletBalanceQuery;
import org.mojave.core.wallet.domain.query.position.WalletBalanceQueryHandler;
import org.mojave.core.wallet.intercom.requestor.query.position.WalletBalanceQueryRequestor;
import org.mojave.core.wallet.intercom.replier.query.position.WalletBalanceQueryReplier;
import org.mojave.core.wallet.contract.query.position.PositionHistoryQuery;
import org.mojave.core.wallet.domain.query.position.PositionHistoryQueryHandler;
import org.mojave.core.wallet.intercom.requestor.query.position.PositionHistoryQueryRequestor;
import org.mojave.core.wallet.intercom.replier.query.position.PositionHistoryQueryReplier;
import org.mojave.core.wallet.contract.query.settlement.SettlementCutoffQuery;
import org.mojave.core.wallet.domain.query.settlement.SettlementCutoffQueryHandler;
import org.mojave.core.wallet.intercom.requestor.query.settlement.SettlementCutoffQueryRequestor;
import org.mojave.core.wallet.intercom.replier.query.settlement.SettlementCutoffQueryReplier;
import org.mojave.core.wallet.contract.query.settlement.SettlementPositionQuery;
import org.mojave.core.wallet.domain.query.settlement.SettlementPositionQueryHandler;
import org.mojave.core.wallet.intercom.requestor.query.settlement.SettlementPositionQueryRequestor;
import org.mojave.core.wallet.intercom.replier.query.settlement.SettlementPositionQueryReplier;
import org.mojave.core.wallet.contract.query.settlement.WalletSettlementQuery;
import org.mojave.core.wallet.domain.query.settlement.WalletSettlementQueryHandler;
import org.mojave.core.wallet.intercom.requestor.query.settlement.WalletSettlementQueryRequestor;
import org.mojave.core.wallet.intercom.replier.query.settlement.WalletSettlementQueryReplier;
import org.mojave.core.wallet.contract.query.settlement.SettlementReconciliationQuery;
import org.mojave.core.wallet.domain.query.settlement.SettlementReconciliationQueryHandler;
import org.mojave.core.wallet.intercom.requestor.query.settlement.SettlementReconciliationQueryRequestor;
import org.mojave.core.wallet.intercom.replier.query.settlement.SettlementReconciliationQueryReplier;
import org.mojave.core.wallet.contract.command.transfer.CommitTransferCommand;
import org.mojave.core.wallet.domain.command.transfer.CommitTransferCommandHandler;
import org.mojave.core.wallet.intercom.requestor.command.transfer.CommitTransferCommandRequestor;
import org.mojave.core.wallet.intercom.replier.command.transfer.CommitTransferCommandReplier;

import io.nats.client.Connection;
import io.nats.client.Nats;
import org.mojave.component.jpa.routing.RoutingEntityManagerConfigurer;
import org.springframework.core.env.MapPropertySource;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mojave.component.jpa.routing.RoutingDataSource;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.contract.exception.WalletOperationException;
import org.mojave.core.wallet.domain.WalletFlyway;
import org.mojave.core.wallet.domain.component.WalletHistoryRecorder;
import org.mojave.core.wallet.domain.component.WalletHistoryRecovery;
import org.mojave.core.wallet.domain.model.PositionHistory;
import org.mojave.core.wallet.domain.model.WalletSettlement;
import org.mojave.core.wallet.domain.model.WalletSettlementCutoff;
import org.mojave.core.wallet.domain.repository.HistoryRecoveryQueue;
import org.mojave.core.wallet.domain.repository.PositionHistoryRepository;
import org.mojave.core.wallet.domain.repository.WalletSettlementRepository;
import org.mojave.core.wallet.domain.repository.WalletSettlementCutoffRepository;
import org.mojave.core.wallet.engine.mysql.MySqlWalletOperationEngine;
import org.mojave.core.wallet.engine.tigerbeetle.TigerBeetleWalletOperationEngine;
import org.mojave.core.wallet.intercom.requestor.WalletRequest;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.wallet.WalletUpdateId;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import tools.jackson.databind.ObjectMapper;
import org.mojave.component.misc.jackson.ObjectMapperFactory;
import org.mojave.component.misc.logger.ObjectLogger;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfEnvironmentVariable(named = "WALLET_NATS_URL", matches = "nats://127[.]0[.]0[.]1:[0-9]+")
class WalletNatsTest {

    private static final String PASSWORD = System.getenv("WALLET_TEST_MYSQL_PASSWORD");
    private static final WalletId A = new WalletId(801);
    private static final WalletId B = new WalletId(802);
    private static final BigDecimal AMOUNT = new BigDecimal("10.1234");
    private static final SettlementWindowId OPEN = new SettlementWindowId(11);
    private static final SettlementWindowId CLOSE = new SettlementWindowId(12);

    @EnableScheduling
    @EnableTransactionManagement
    static class Transactions { }

    private static String url(final String database) {

        return "jdbc:mysql://127.0.0.1:" + System.getenv("WALLET_TEST_MYSQL_PORT") + "/" + database +
            "?allowPublicKeyRetrieval=true&sslMode=DISABLED";
    }

    @Test
    void mysql() throws Exception {

        final var settings = new MySqlWalletOperationEngine.WalletDbSettings(
            new MySqlWalletOperationEngine.WalletDbSettings.Connection(
                url("wallet_nats_engine"), "root", PASSWORD, 30_000, 5_000, 1_800_000, 600_000, 300_000),
            new MySqlWalletOperationEngine.WalletDbSettings.Pool("nats-test", 1, 5));

        try (final var engine = new MySqlWalletOperationEngine(settings)) {
            this.run(engine, url("wallet_nats_mysql"));
        }
    }

    @Test
    void tigerBeetle() throws Exception {

        final var settings = new TigerBeetleWalletOperationEngine.WalletDbSettings(
            BigInteger.ZERO, List.of(System.getProperty("tigerbeetle.emptyReplica")), 924);

        try (final var engine = new TigerBeetleWalletOperationEngine(settings)) {
            this.run(engine, url("wallet_nats_tiger"));
        }
    }

    private void run(final WalletOperationEngine engine, final String url) throws Exception {

        WalletFlyway.migrate(url, "root", PASSWORD);

        final var source = new DriverManagerDataSource(url, "root", PASSWORD);
        final var routing = new RoutingDataSource();
        routing.setTargetDataSources(Map.of("write", source));
        routing.setDefaultTargetDataSource(source);
        routing.afterPropertiesSet();

        final var jdbc = new JdbcTemplate(source);
        jdbc.update("""
            INSERT INTO wlt_wallet (wallet_id, wallet_owner_id, currency, tag, name)
            VALUES (801, 801, 'USD', 'TEST', 'A'), (802, 802, 'USD', 'TEST', 'B')
            """);

        final var configuration = RoutingEntityManagerConfigurer.configure(routing,
            new RoutingEntityManagerConfigurer.Settings("wallet-nats", false, false),
            PositionHistory.class.getPackageName());
        configuration.afterPropertiesSet();

        final var address = System.getenv("WALLET_NATS_URL");
        final var mapper = ObjectMapperFactory.createJsonMapper();
        ObjectLogger.init(mapper);

        try (final var factory = configuration.getObject();
             final var server = Nats.connect(address);
             final var client = Nats.connect(address);
             final var context = new AnnotationConfigApplicationContext()) {

            final var repositories = new JpaRepositoryFactory(SharedEntityManagerCreator.createSharedEntityManager(factory));

            context.getEnvironment().getPropertySources().addFirst(
                new MapPropertySource("test", Map.of("wallet.history.recovery.delay", "200")));
            context.registerBean(JpaTransactionManager.class, () -> new JpaTransactionManager(factory));
            context.registerBean(Connection.class, () -> server);
            context.registerBean(ObjectMapper.class, () -> mapper);
            context.registerBean(WalletOperationEngine.class, () -> engine);
            context.registerBean(RoutingDataSource.class, () -> routing);
            context.registerBean(PositionHistoryRepository.class,
                () -> repositories.getRepository(PositionHistoryRepository.class));
            context.registerBean(WalletSettlementCutoffRepository.class,
                () -> repositories.getRepository(WalletSettlementCutoffRepository.class));
            context.registerBean(WalletSettlementRepository.class,
                () -> repositories.getRepository(WalletSettlementRepository.class));
            context.register(Transactions.class, WalletReply.class, HistoryRecoveryQueue.class,
                WalletHistoryRecorder.class, WalletHistoryRecovery.class);
            context.register(CreateSettlementCutoffCommandHandler.class, CreateSettlementCutoffCommandReplier.class);
            context.register(SettlePayableCommandHandler.class, SettlePayableCommandReplier.class);
            context.register(SettleReceivableCommandHandler.class, SettleReceivableCommandReplier.class);
            context.register(WalletBalanceQueryHandler.class, WalletBalanceQueryReplier.class);
            context.register(PositionHistoryQueryHandler.class, PositionHistoryQueryReplier.class);
            context.register(SettlementCutoffQueryHandler.class, SettlementCutoffQueryReplier.class);
            context.register(SettlementPositionQueryHandler.class, SettlementPositionQueryReplier.class);
            context.register(WalletSettlementQueryHandler.class, WalletSettlementQueryReplier.class);
            context.register(SettlementReconciliationQueryHandler.class, SettlementReconciliationQueryReplier.class);
            context.register(CommitTransferCommandHandler.class, CommitTransferCommandReplier.class);
            context.refresh();
            server.flush(Duration.ofSeconds(2));

            final var request = new WalletRequest(client, mapper);
            final var commit = new CommitTransferCommandRequestor(client, mapper);

            this.transfer(engine, jdbc, request, commit);
            this.settle(request, jdbc);
        }
    }

    private void transfer(final WalletOperationEngine engine, final JdbcTemplate jdbc,
                          final WalletRequest request,
                          final CommitTransferCommandRequestor commit) throws Exception {

        engine.account().create(A, null, null, null);
        engine.account().create(B, null, null, null);
        engine.liquidity().deposit(A, AMOUNT, null, null, null);
        engine.liquidity().allocate(A, AMOUNT, null, null, null);

        final var cutoff = new CreateSettlementCutoffCommandRequestor(request);
        final var opening = cutoff.execute(new CreateSettlementCutoffCommand.Input(OPEN));
        final var lookup = new SettlementCutoffQueryRequestor(request);

        assertEquals(opening, cutoff.execute(new CreateSettlementCutoffCommand.Input(OPEN)));
        assertEquals(opening, lookup.get(new SettlementCutoffQuery.Input(OPEN)));

        final var reservation = engine.liquidity().reserve(A, B, AMOUNT, null, null, null);
        final var input = new CommitTransferCommand.Input(new WalletUpdateId(reservation.id()));
        final var history = new PositionHistoryQueryRequestor(request);
        final var page = new PositionHistoryQuery.Input(A, 0, 10);

        assertEquals(0, history.get(page).total());
        assertTrue(history.get(page).entries().isEmpty());

        jdbc.execute("""
            CREATE TRIGGER reject_history BEFORE INSERT ON wlt_position_history
            FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Injected failure'
            """);
        assertThrows(RuntimeException.class, () -> commit.execute(input));
        jdbc.execute("DROP TRIGGER reject_history");

        assertEquals(reservation.id(), jdbc.queryForObject(
            "SELECT reservation_id FROM wlt_history_recovery", BigDecimal.class).toBigIntegerExact());

        awaitRecovery(jdbc);
        assertEquals(1, history.get(page).total());
        assertEquals(AMOUNT.negate(), history.get(page).entries().getFirst().change());
        assertEquals(input.walletUpdateId(), commit.execute(input).walletUpdateId());

        jdbc.execute("""
            CREATE TRIGGER reject_cutoff BEFORE INSERT ON wlt_settlement_cutoff
            FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Injected cutoff failure'
            """);
        assertThrows(RuntimeException.class, () -> cutoff.execute(new CreateSettlementCutoffCommand.Input(CLOSE)));
        jdbc.execute("DROP TRIGGER reject_cutoff");

        awaitRecovery(jdbc);
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM wlt_settlement_cutoff", Integer.class));

        final var balances = new WalletBalanceQueryRequestor(request);
        assertEquals(0, balances.get(new WalletBalanceQuery.Input(A, opening.timestamp())).position().signum());
        assertEquals(AMOUNT.negate(), balances.get(new WalletBalanceQuery.Input(A, 0)).position());
    }

    private static void awaitRecovery(final JdbcTemplate jdbc) throws InterruptedException {

        assertEquals(1, jdbc.update("UPDATE wlt_history_recovery SET retry_at = 0"));

        final var deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();

        while (jdbc.queryForObject("SELECT COUNT(*) FROM wlt_history_recovery", Integer.class) != 0) {

            assertTrue(System.nanoTime() < deadline, "Scheduled recovery did not clear the failed write.");
            Thread.sleep(50);
        }
    }

    private void settle(final WalletRequest request, final JdbcTemplate jdbc) throws Exception {

        final var positions = new SettlementPositionQueryRequestor(request);
        final var payable = new SettlePayableCommandRequestor(request);
        final var receivable = new SettleReceivableCommandRequestor(request);
        final var lookup = new WalletSettlementQueryRequestor(request);
        final var reconcile = new SettlementReconciliationQueryRequestor(request);
        final var roster = new SettlementReconciliationQuery.Input(OPEN, CLOSE, List.of(A, B));
        final var payment = new SettlePayableCommand.Input(A, OPEN, CLOSE, AMOUNT);

        assertEquals(AMOUNT, positions.get(new SettlementPositionQuery.Input(A, OPEN, CLOSE)).payable());
        assertEquals(0, reconcile.get(roster).completedPostingCount());
        assertThrows(WalletOperationException.class,
            () -> payable.execute(new SettlePayableCommand.Input(A, OPEN, CLOSE, BigDecimal.ONE)));

        jdbc.execute("""
            CREATE TRIGGER reject_receipt BEFORE INSERT ON wlt_settlement
            FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Injected receipt failure'
            """);
        assertThrows(RuntimeException.class, () -> payable.execute(payment));
        jdbc.execute("DROP TRIGGER reject_receipt");

        awaitRecovery(jdbc);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM wlt_settlement", Integer.class));

        final var posted = lookup.get(new WalletSettlementQuery.Input(A, CLOSE));
        assertThrows(WalletOperationException.class,
            () -> payable.execute(new SettlePayableCommand.Input(A, OPEN, CLOSE, BigDecimal.ONE)));

        try (final var pool = Executors.newVirtualThreadPerTaskExecutor()) {

            final var debit = pool.submit(() -> payable.execute(payment));
            final var credit = pool.submit(() -> receivable.execute(
                new SettleReceivableCommand.Input(B, OPEN, CLOSE, AMOUNT)));

            assertEquals(posted, debit.get());
            assertEquals(credit.get(), lookup.get(new WalletSettlementQuery.Input(B, CLOSE)));
        }

        assertTrue(reconcile.get(roster).reconciled());
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM wlt_settlement", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM wlt_history_recovery", Integer.class));
    }
}
