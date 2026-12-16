package org.mojave.core.wallet.domain;

import java.util.List;
import org.hibernate.Session;
import org.mojave.core.wallet.domain.command.transfer.TransferReservationWriter;
import org.mojave.core.wallet.domain.model.Wallet;
import org.mojave.core.wallet.domain.repository.WalletRepository;
import org.mojave.core.wallet.contract.command.position.CutoffId;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CutoffReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CutoffPositionReceipt;
import org.mojave.core.wallet.domain.model.CutoffPosition;
import org.mojave.core.wallet.domain.model.CutoffWindow;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CommittedTransfer;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.ReservedTransfer;
import org.mojave.scheme.rule.enums.Currency;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InvalidReservationException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.domain.command.transfer.WalletHistoryRecorder;
import org.mojave.core.wallet.domain.model.PositionHistory;
import org.mojave.core.wallet.domain.model.TransferReservation;
import org.mojave.core.wallet.domain.model.TransferReservationId;
import org.mojave.core.wallet.domain.repository.PositionHistoryRepository;
import org.mojave.core.wallet.domain.repository.TransferReservationRepository;
import org.mojave.core.wallet.engine.mysql.MySqlWalletOperationEngine;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.DriverManager;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WalletHistoryTest {

    private static final WalletId SOURCE = new WalletId(9011);
    private static final WalletId DESTINATION = new WalletId(9012);
    private static final BigDecimal AMOUNT = new BigDecimal("12.3456");

    @Test
    void cutoffHistoryCopiesEngineReceiptAndRejectsInconsistentTotals() {

        final var id = new CutoffId(2);
        final var opening = new BigDecimal("100.0000");
        final var closing = new BigDecimal("60.0000");
        final var expected = new BigDecimal("40.0000");

        final var from = new CutoffPositionReceipt(SOURCE, opening, closing, expected, BigDecimal.ZERO);
        final var to = new CutoffPositionReceipt(DESTINATION, opening.negate(), closing.negate(), BigDecimal.ZERO, expected);
        final var receipt = new CutoffReceipt(id, new CutoffId(1), 2L, Instant.EPOCH, expected, expected, List.of(from, to));

        final var debit = new CutoffPosition(id, from);
        final var credit = new CutoffPosition(id, to);
        final var window = new CutoffWindow(receipt);

        assertEquals(1L, window.getPreviousCutoffId());
        assertEquals(opening, debit.getOpeningPosition());
        assertEquals(closing, debit.getClosingPosition());
        assertEquals(expected, debit.getPayable());
        assertEquals(0, debit.getReceivable().signum());
        assertEquals(expected, credit.getReceivable());
        assertEquals(0, credit.getPayable().signum());
        assertEquals(expected, window.getTotalPayable());
        assertEquals(expected, window.getTotalReceivable());

        assertThrows(IllegalStateException.class,
            () -> new CutoffReceipt(id, null, 2L, Instant.EPOCH, expected, expected, List.of(from)));
        assertThrows(IllegalArgumentException.class, () -> new CutoffId(0));
    }

    @Test
    void reservationRequiresMatchingCommitment() {

        final var id = new WalletOperationId(BigInteger.ONE.shiftLeft(125));
        final var transfer = new ReservedTransfer(id, SOURCE, DESTINATION, AMOUNT);
        final var reservation = new TransferReservation(transfer, Currency.USD);
        final var receipt = new CommittedTransfer(id, SOURCE, DESTINATION, AMOUNT, Instant.now());

        assertEquals(TransferReservation.Status.REQUESTED, reservation.getStatus());
        assertEquals(new TransferReservationId(id.id()), reservation.getId());
        assertEquals(id, reservation.getId().toOperationId());
        assertEquals(transfer, reservation.transfer());

        reservation.confirm();

        assertThrows(IllegalStateException.class, reservation::reject);
        assertThrows(IllegalStateException.class, () -> reservation.commit(
            new CommittedTransfer(id, SOURCE, DESTINATION, AMOUNT.add(BigDecimal.ONE), Instant.now())));
        assertEquals(TransferReservation.Status.RESERVED, reservation.getStatus());

        reservation.beginCommit(Instant.EPOCH);

        assertEquals(TransferReservation.Status.COMMITTING, reservation.getStatus());
        assertEquals(30L, reservation.getRetryAt());
        assertThrows(IllegalStateException.class, () -> reservation.beginCommit(Instant.EPOCH));

        reservation.scheduleRetry(Instant.ofEpochSecond(30));
        assertEquals(90L, reservation.getRetryAt());
        assertEquals(1, reservation.getAttempts());

        reservation.commit(receipt);
        reservation.commit(receipt);

        assertNull(reservation.getRetryAt());
        assertThrows(IllegalStateException.class, () -> reservation.scheduleRetry(Instant.now()));

        assertEquals(TransferReservation.Status.COMMITTED, reservation.getStatus());

        final var rejected = new TransferReservation(transfer, Currency.USD);

        rejected.reject();

        assertThrows(IllegalStateException.class, rejected::confirm);
        assertThrows(IllegalStateException.class, () -> rejected.commit(receipt));
    }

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
                INSERT INTO wlt_wallet (wallet_id, wallet_owner_id, currency, tag, name, lifecycle)
                VALUES (9011, 9011, 'USD', 'TEST', 'Source', 'ACTIVATED'), (9012, 9012, 'USD', 'TEST', 'Destination', 'ACTIVATED')
                """);
        }

        final var configuration = new Configuration()
            .setProperty("hibernate.connection.url", url)
            .setProperty("hibernate.connection.username", "root")
            .setProperty("hibernate.connection.password", password)
            .addAnnotatedClass(Wallet.class)
            .addAnnotatedClass(PositionHistory.class)
            .addAnnotatedClass(TransferReservation.class);

        try (final var engine = new MySqlWalletOperationEngine(settings);
             final var factory = configuration.buildSessionFactory();
             final var session = factory.openSession()) {

            final var repositories = new JpaRepositoryFactory(session);
            final var positions = repositories.getRepository(PositionHistoryRepository.class);
            final var recorder = new WalletHistoryRecorder(
                positions, repositories.getRepository(TransferReservationRepository.class));

            engine.account().create(SOURCE, null, null, null);
            engine.account().create(DESTINATION, null, null, null);
            engine.liquidity().deposit(SOURCE, AMOUNT, null, null, null);
            engine.liquidity().allocate(SOURCE, AMOUNT, null, null, null);

            final var id = engine.liquidity().reserve(SOURCE, DESTINATION, AMOUNT, null, null, null);

            session.beginTransaction();
            assertThrows(InvalidReservationException.class, () -> engine.liquidity().lookupCommittedTransfer(id));
            assertEquals(0, positions.count());

            final var receipt = engine.liquidity().commit(id);

            recorder.recordTransfer(receipt);
            assertEquals(1, positions.count());
            session.getTransaction().rollback();
            session.clear();

            assertEquals(0, positions.count());

            for (var attempt = 0; attempt < 2; attempt++) {

                session.beginTransaction();
                recorder.recordTransfer(engine.liquidity().lookupCommittedTransfer(id));
                session.getTransaction().commit();
                session.clear();
            }

            assertEquals(1, positions.count());

            final var page = PageRequest.of(0, 10);
            final var debit = positions.findByWalletId(SOURCE, page).getContent().getFirst();
            final var credit = positions.findByWalletId(DESTINATION, page).getContent().getFirst();

            assertEquals(AMOUNT.negate(), debit.changeFor(SOURCE));
            assertEquals(AMOUNT, credit.changeFor(DESTINATION));

            verifyReservationRollback(session, repositories, recorder);
        }
    }

    private static void verifyReservationRollback(final Session session, final JpaRepositoryFactory repositories,
                                                  final WalletHistoryRecorder recorder) {

        final var reservations = repositories.getRepository(TransferReservationRepository.class);
        final var positions = repositories.getRepository(PositionHistoryRepository.class);
        final var writer = new TransferReservationWriter(
            repositories.getRepository(WalletRepository.class), reservations);

        final var id = new WalletOperationId(BigInteger.ONE.shiftLeft(124));
        final var transfer = new ReservedTransfer(id, SOURCE, DESTINATION, AMOUNT);
        final var posted = new CommittedTransfer(id, SOURCE, DESTINATION, AMOUNT, Instant.now());

        session.beginTransaction();
        final var reservation = writer.request(transfer, Currency.USD);
        session.getTransaction().commit();
        session.clear();

        reservation.confirm();

        session.beginTransaction();
        writer.resolve(reservation);
        session.getTransaction().commit();
        session.clear();

        final var key = reservation.getId();

        session.beginTransaction();
        recorder.beginCommit(key);
        session.getTransaction().commit();
        session.clear();

        session.beginTransaction();
        recorder.recordTransfer(posted);
        session.flush();
        session.getTransaction().rollback();
        session.clear();

        session.beginTransaction();
        assertEquals(TransferReservation.Status.COMMITTING, reservations.findById(key).orElseThrow().getStatus());
        assertEquals(false, positions.existsById(key.toEngineOperationId()));
        session.getTransaction().commit();
        session.clear();

        for (var attempt = 0; attempt < 2; attempt++) {

            session.beginTransaction();
            recorder.recordTransfer(posted);
            session.getTransaction().commit();
            session.clear();
        }

        final var saved = reservations.findById(key).orElseThrow();

        assertEquals(transfer, saved.transfer());
        assertEquals(TransferReservation.Status.COMMITTED, saved.getStatus());
        assertNull(saved.getRetryAt());
        assertEquals(2, positions.count());
    }
}
