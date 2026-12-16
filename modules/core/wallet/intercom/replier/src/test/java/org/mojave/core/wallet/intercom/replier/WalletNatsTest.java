package org.mojave.core.wallet.intercom.replier;

import java.util.ArrayList;
import java.util.concurrent.Future;
import java.util.concurrent.Executors;
import org.mojave.core.wallet.contract.command.position.CutoffId;
import org.mojave.core.wallet.contract.command.position.CutoffPositionsCommand;
import org.mojave.core.wallet.domain.command.position.CutoffPositionsCommandHandler;
import org.mojave.core.wallet.domain.repository.CutoffHistoryRepository;
import org.mojave.core.wallet.domain.repository.CutoffPositionRepository;
import org.mojave.core.wallet.domain.repository.CutoffWindowRepository;
import org.mojave.core.wallet.intercom.replier.command.position.CutoffPositionsCommandReplier;
import org.mojave.core.wallet.intercom.requestor.command.position.CutoffPositionsCommandRequestor;
import org.mojave.core.wallet.contract.query.position.WalletBalanceQuery;
import org.mojave.core.wallet.domain.query.position.WalletBalanceQueryHandler;
import org.mojave.core.wallet.intercom.requestor.query.position.WalletBalanceQueryRequestor;
import org.mojave.core.wallet.intercom.replier.query.position.WalletBalanceQueryReplier;
import org.mojave.core.wallet.contract.query.position.PositionHistoryQuery;
import org.mojave.core.wallet.domain.query.position.PositionHistoryQueryHandler;
import org.mojave.core.wallet.intercom.requestor.query.position.PositionHistoryQueryRequestor;
import org.mojave.core.wallet.intercom.replier.query.position.PositionHistoryQueryReplier;
import org.mojave.core.wallet.contract.command.transfer.CommitTransferCommand;
import org.mojave.core.wallet.domain.command.transfer.CommitTransferCommandHandler;
import org.mojave.core.wallet.intercom.requestor.command.transfer.CommitTransferCommandRequestor;
import org.mojave.core.wallet.intercom.replier.command.transfer.CommitTransferCommandReplier;
import org.mojave.core.wallet.intercom.replier.command.transfer.TransferCommandExecutor;

import io.nats.client.Connection;
import io.nats.client.Nats;
import org.mojave.component.jpa.routing.RoutingEntityManagerConfigurer;
import org.springframework.core.env.MapPropertySource;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mojave.component.jpa.routing.RoutingDataSource;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.domain.WalletFlyway;
import org.mojave.core.wallet.domain.command.transfer.WalletHistoryRecorder;
import org.mojave.core.wallet.domain.command.transfer.WalletHistoryRecovery;
import org.mojave.core.wallet.domain.model.PositionHistory;
import org.mojave.core.wallet.domain.command.transfer.HistoryRecoveryQueue;
import org.mojave.core.wallet.domain.repository.PositionHistoryRepository;
import org.mojave.core.wallet.domain.repository.TransferReservationRepository;
import org.mojave.core.wallet.engine.mysql.MySqlWalletOperationEngine;
import org.mojave.core.wallet.engine.tigerbeetle.TigerBeetleWalletOperationEngine;
import org.mojave.core.wallet.intercom.requestor.WalletRequest;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.wallet.EngineOperationId;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfEnvironmentVariable(named = "WALLET_NATS_URL", matches = "nats://127[.]0[.]0[.]1:[0-9]+")
class WalletNatsTest {

    private static final String PASSWORD = System.getenv("WALLET_TEST_MYSQL_PASSWORD");
    private static final WalletId A = new WalletId(801);
    private static final WalletId B = new WalletId(802);
    private static final BigDecimal AMOUNT = new BigDecimal("10.1234");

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
            context.registerBean(TransferReservationRepository.class,
                () -> repositories.getRepository(TransferReservationRepository.class));
            context.registerBean(PositionHistoryRepository.class,
                () -> repositories.getRepository(PositionHistoryRepository.class));
            context.registerBean(CutoffWindowRepository.class,
                () -> repositories.getRepository(CutoffWindowRepository.class));
            context.registerBean(CutoffPositionRepository.class,
                () -> repositories.getRepository(CutoffPositionRepository.class));
            context.register(CutoffHistoryRepository.class, CutoffPositionsCommandHandler.class, CutoffPositionsCommandReplier.class);
            context.register(Transactions.class, WalletReply.class, HistoryRecoveryQueue.class,
                WalletHistoryRecorder.class, WalletHistoryRecovery.class);
            context.register(WalletBalanceQueryHandler.class, WalletBalanceQueryReplier.class);
            context.register(PositionHistoryQueryHandler.class, PositionHistoryQueryReplier.class);
            context.register(TransferCommandExecutor.class, CommitTransferCommandHandler.class, CommitTransferCommandReplier.class);
            context.refresh();
            server.flush(Duration.ofSeconds(2));

            final var request = new WalletRequest(client, mapper);
            final var commit = new CommitTransferCommandRequestor(client, mapper);

            this.transfer(engine, jdbc, request, commit);
            this.concurrentCutoffs(context.getBean(CutoffPositionsCommandHandler.class), jdbc);
            this.legacyRecovery(engine, jdbc, commit);

            if (engine instanceof TigerBeetleWalletOperationEngine) {
                this.pagedCutoff(engine, jdbc, request);
            }
        }
    }

    private void transfer(final WalletOperationEngine engine, final JdbcTemplate jdbc,
                          final WalletRequest request,
                          final CommitTransferCommandRequestor commit) throws Exception {

        final var cutoff = new CutoffPositionsCommandRequestor(request);
        final var empty = new CutoffPositionsCommand.Input(new CutoffId(10));

        assertTrue(cutoff.execute(empty).positions().isEmpty());

        engine.account().create(A, null, null, null);
        engine.account().create(B, null, null, null);
        engine.liquidity().deposit(A, AMOUNT, null, null, null);
        engine.liquidity().allocate(A, AMOUNT, null, null, null);

        final var reservation = engine.liquidity().reserve(A, B, AMOUNT, null, null, null);
        jdbc.update("""
            INSERT INTO wlt_transfer_reservation
                (reservation_id, source_wallet_id, destination_wallet_id, amount, currency, status, rec_version)
            VALUES (?, ?, ?, ?, 'USD', 'RESERVED', 0)
            """, new BigDecimal(reservation.id()), A.getId(), B.getId(), AMOUNT);

        final var input = new CommitTransferCommand.Input(new EngineOperationId(reservation.id()));
        final var history = new PositionHistoryQueryRequestor(request);
        final var page = new PositionHistoryQuery.Input(A, 0, 10);

        final var pending = new CutoffPositionsCommand.Input(new CutoffId(20));
        final var held = cutoff.execute(pending);
        assertEquals(2, held.positions().size());
        assertTrue(held.positions().stream().allMatch(row -> row.payable().signum() == 0 && row.receivable().signum() == 0));

        assertEquals(0, history.get(page).total());
        assertTrue(history.get(page).entries().isEmpty());

        jdbc.execute("""
            CREATE TRIGGER reject_history BEFORE INSERT ON wlt_position_history
            FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Injected failure'
            """);
        assertThrows(RuntimeException.class, () -> commit.execute(input));
        jdbc.execute("DROP TRIGGER reject_history");

        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM wlt_history_recovery", Integer.class));
        assertEquals("COMMITTING", jdbc.queryForObject("SELECT status FROM wlt_transfer_reservation", String.class));
        assertEquals(0, history.get(page).total());

        awaitRecovery(jdbc);

        assertEquals("COMMITTED", jdbc.queryForObject("SELECT status FROM wlt_transfer_reservation", String.class));
        assertEquals(1, history.get(page).total());
        assertEquals(AMOUNT.negate(), history.get(page).entries().getFirst().change());
        assertEquals(input.engineOperationId(), commit.execute(input).engineOperationId());

        assertEquals(held, cutoff.execute(pending));
        assertTrue(cutoff.execute(empty).positions().isEmpty());

        final var posted = new CutoffPositionsCommand.Input(new CutoffId(30));
        jdbc.execute("""
            CREATE TRIGGER reject_cutoff BEFORE INSERT ON wlt_cutoff_position
            FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Injected cutoff failure'
            """);
        assertThrows(RuntimeException.class, () -> cutoff.execute(posted));
        jdbc.execute("DROP TRIGGER reject_cutoff");

        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM wlt_cutoff_window WHERE cutoff_id = 30", Integer.class));

        final var reverse = engine.liquidity().reserve(B, A, AMOUNT, null, null, null);
        jdbc.update("""
            INSERT INTO wlt_transfer_reservation
                (reservation_id, source_wallet_id, destination_wallet_id, amount, currency, status, rec_version)
            VALUES (?, ?, ?, ?, 'USD', 'RESERVED', 0)
            """, new BigDecimal(reverse.id()), B.getId(), A.getId(), AMOUNT);

        final var reverseInput = new CommitTransferCommand.Input(new EngineOperationId(reverse.id()));

        try (final var workers = Executors.newFixedThreadPool(4)) {

            final var replies = new ArrayList<Future<CommitTransferCommand.Output>>();

            for (var i = 0; i < 4; i++) {
                replies.add(workers.submit(() -> commit.execute(reverseInput)));
            }

            for (final var reply : replies) {
                assertEquals(reverseInput.engineOperationId(), reply.get().engineOperationId());
            }
        }

        assertEquals(2, history.get(page).total());
        assertEquals(2, jdbc.queryForObject("""
            SELECT COUNT(*) FROM wlt_transfer_reservation
            WHERE status = 'COMMITTED' AND retry_at IS NULL
            """, Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM wlt_history_recovery", Integer.class));

        final var next = cutoff.execute(new CutoffPositionsCommand.Input(new CutoffId(40)));

        assertEquals(30L, jdbc.queryForObject(
            "SELECT previous_cutoff_id FROM wlt_cutoff_window WHERE cutoff_id = 40", Long.class));
        assertEquals(0, jdbc.queryForObject(
            "SELECT COUNT(*) FROM wlt_cutoff_window WHERE cutoff_id = 30", Integer.class));

        final var recovered = cutoff.execute(posted);

        assertEquals(20L, jdbc.queryForObject(
            "SELECT previous_cutoff_id FROM wlt_cutoff_window WHERE cutoff_id = 30", Long.class));

        assertEquals(A, recovered.positions().getFirst().walletId());
        assertEquals(AMOUNT, recovered.positions().getFirst().payable());
        assertEquals(AMOUNT, recovered.positions().getLast().receivable());
        assertEquals(AMOUNT, next.positions().getFirst().receivable());
        assertEquals(AMOUNT, next.positions().getLast().payable());
        assertEquals(recovered, cutoff.execute(posted));

        // A duplicate must never overwrite conflicting history or move the engine boundary.
        jdbc.update("UPDATE wlt_cutoff_window SET engine_timestamp = engine_timestamp + 1 WHERE cutoff_id = 30");
        assertThrows(RuntimeException.class, () -> cutoff.execute(posted));
        jdbc.update("UPDATE wlt_cutoff_window SET engine_timestamp = engine_timestamp - 1 WHERE cutoff_id = 30");

        assertEquals(recovered, cutoff.execute(posted));

        final var balances = new WalletBalanceQueryRequestor(request);
        assertEquals(0, balances.get(new WalletBalanceQuery.Input(A, 0)).position().signum());
    }

    private void legacyRecovery(final WalletOperationEngine engine, final JdbcTemplate jdbc,
                                final CommitTransferCommandRequestor commit) throws Exception {

        // A pre-migration queue entry can outlive the replier that created it.
        final var id = engine.liquidity().reserve(A, B, AMOUNT, null, null, null);

        engine.liquidity().commit(id);
        jdbc.update("""
            INSERT INTO wlt_history_recovery (attempt_id, reservation_id, retry_at)
            VALUES (UUID(), ?, 0)
            """, new BigDecimal(id.id()));

        final var deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();

        while (jdbc.queryForObject("SELECT COUNT(*) FROM wlt_history_recovery", Integer.class) != 0) {

            assertTrue(System.nanoTime() < deadline, "Legacy recovery entry was not cleared.");
            Thread.sleep(50);
        }

        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM wlt_position_history WHERE reservation_id = ?",
            Integer.class, new BigDecimal(id.id())));

        final var reverse = engine.liquidity().reserve(B, A, AMOUNT, null, null, null);
        final var input = new CommitTransferCommand.Input(new EngineOperationId(reverse.id()));

        assertEquals(input.engineOperationId(), commit.execute(input).engineOperationId());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM wlt_history_recovery", Integer.class));
    }

    private void pagedCutoff(final WalletOperationEngine engine, final JdbcTemplate jdbc,
                             final WalletRequest request) throws Exception {

        try (final var workers = Executors.newFixedThreadPool(16)) {

            final var creates = new ArrayList<Future<?>>();

            for (var index = 0; index < 511; index++) {

                final var id = 2000L + index;
                jdbc.update("""
                    INSERT INTO wlt_wallet (wallet_id, wallet_owner_id, currency, tag, name)
                    VALUES (?, ?, 'USD', 'TEST', ?)
                    """, id, id, "Wallet " + id);

                creates.add(workers.submit(() -> engine.account().create(new WalletId(id), null, null, null)));
            }

            for (final var create : creates) {
                create.get();
            }
        }

        final var cutoff = new CutoffPositionsCommandRequestor(request);
        final var input = new CutoffPositionsCommand.Input(new CutoffId(60));
        final var output = cutoff.execute(input);

        assertEquals(513, output.positions().size());
        assertEquals(output, cutoff.execute(input));
    }

    private void concurrentCutoffs(final CutoffPositionsCommand command, final JdbcTemplate jdbc) throws Exception {

        final var first = new CutoffPositionsCommand.Input(new CutoffId(50));
        final var second = new CutoffPositionsCommand.Input(new CutoffId(45));

        try (final var workers = Executors.newVirtualThreadPerTaskExecutor()) {

            final var one = workers.submit(() -> command.execute(first));
            final var two = workers.submit(() -> command.execute(second));
            final var duplicate = workers.submit(() -> command.execute(first));

            assertEquals(one.get(), duplicate.get());
            assertEquals(second.cutoffId(), two.get().cutoffId());
            assertTrue(one.get().positions().stream().allMatch(row ->
                row.payable().signum() == 0 && row.receivable().signum() == 0));
        }

        assertEquals(2, jdbc.queryForObject("""
            SELECT COUNT(*) FROM wlt_cutoff_window
            WHERE cutoff_id IN (45, 50) AND previous_cutoff_id IN (40, 45, 50)
            """, Integer.class));
        assertEquals(4, jdbc.queryForObject("""
            SELECT COUNT(*) FROM wlt_cutoff_position WHERE cutoff_id IN (45, 50)
            """, Integer.class));
    }

    private static void awaitRecovery(final JdbcTemplate jdbc) throws InterruptedException {

        assertEquals(1, jdbc.update("UPDATE wlt_transfer_reservation SET retry_at = 0 WHERE status = 'COMMITTING'"));

        final var deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();

        while (jdbc.queryForObject(
            "SELECT COUNT(*) FROM wlt_transfer_reservation WHERE status = 'COMMITTING'", Integer.class) != 0) {

            assertTrue(System.nanoTime() < deadline, "Scheduled recovery did not clear the failed write.");
            Thread.sleep(50);
        }
    }
}
