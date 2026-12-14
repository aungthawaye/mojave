package org.mojave.core.wallet.engine.tigerbeetle;

import com.tigerbeetle.Client;
import com.tigerbeetle.IdBatch;
import com.tigerbeetle.UInt128;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashBalanceLimitExceededException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.DuplicateWalletIdException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientCashException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientLiquidityException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InvalidReservationException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.engine.mysql.MySqlWalletOperationEngine;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.support.Amounts;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.springframework.dao.DataAccessException;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EnabledIfEnvironmentVariable(named = "WALLET_TEST_MYSQL_PORT", matches = "[0-9]+")
@EnabledIfSystemProperty(named = "tigerbeetle.emptyReplica", matches = ".+")
class WalletEngineParityTest {

    private static final int LEDGER = 920;
    private static final BigDecimal UNIT = new BigDecimal("0.0001");
    private static final BigDecimal ONE = new BigDecimal("1.0000");
    private static final BigDecimal ZERO = new BigDecimal("0.0000");

    private MySqlWalletOperationEngine.WalletDbSettings mysqlSettings;
    private MySqlWalletOperationEngine mysql;
    private TigerBeetleWalletOperationEngine tiger;
    private Connection sql;
    private Client inspector;

    @BeforeAll
    void open() throws Exception {

        final var url = "jdbc:mysql://127.0.0.1:" + System.getenv("WALLET_TEST_MYSQL_PORT") +
            "/wallet_test?allowPublicKeyRetrieval=true&sslMode=DISABLED";
        final var password = System.getenv("WALLET_TEST_MYSQL_PASSWORD");
        this.mysqlSettings = new MySqlWalletOperationEngine.WalletDbSettings(
            new MySqlWalletOperationEngine.WalletDbSettings.Connection(
                url, "root", password, 30_000, 5_000, 1_800_000, 600_000, 300_000),
            new MySqlWalletOperationEngine.WalletDbSettings.Pool("wallet-parity", 3, 12));
        final var tigerSettings = new TigerBeetleWalletOperationEngine.WalletDbSettings(
            BigInteger.ZERO, List.of(System.getProperty("tigerbeetle.emptyReplica")), LEDGER);

        this.mysql = new MySqlWalletOperationEngine(this.mysqlSettings);
        this.sql = DriverManager.getConnection(url, "root", password);
        this.sql.setReadOnly(true);

        this.tiger = new TigerBeetleWalletOperationEngine(tigerSettings);
        this.inspector = tigerSettings.openClient();
    }

    @AfterAll
    void close() throws Exception {

        try (final var mysqlEngine = this.mysql;
             final var tigerEngine = this.tiger;
             final var reader = this.inspector;
             final var connection = this.sql) {
            // Close all resources even after partial initialization.
        }
    }

    @Test
    void mysqlCutoffWaitsForEarlierHistoryAndSurvivesReopen() throws Exception {

        final var wallet = new WalletId(501);
        final var window = new SettlementWindowId(501);
        final var database = this.mysqlSettings.connection();

        this.mysql.account().create(wallet, null, null, null);

        try (final var executor = Executors.newVirtualThreadPerTaskExecutor();
             final var writer = DriverManager.getConnection(database.url(), database.username(), database.password());
             final var statement = writer.createStatement()) {

            // Pause a write between recording its history and committing the transaction.
            writer.setAutoCommit(false);
            statement.executeUpdate("UPDATE mwe_wallet SET cash = 1 WHERE wallet_id = 501");
            statement.execute("CALL sp_record_wallet_history(501, NULL)");

            final var request = executor.submit(() -> this.mysql.settlement().cutoff(window));

            try {

                this.awaitGateWait();
                assertTrue(!request.isDone());

                writer.commit();
            } catch (final Exception | AssertionError failure) {

                writer.rollback();

                throw failure;
            }

            final var marker = request.get(10, TimeUnit.SECONDS);

            this.mysql.liquidity().withdraw(wallet, ONE, null, null, null);

            try (final var reopened = new MySqlWalletOperationEngine(this.mysqlSettings)) {

                assertEquals(marker, reopened.settlement().lookupCutoff(window));
                assertEquals(marker, reopened.settlement().cutoff(window));
                assertEquals(ONE, reopened.position().snapshot(wallet, marker.timestamp()).cash());
                assertEquals(ZERO, reopened.position().balance(wallet).cash());
            }
        }
    }

    private void awaitGateWait() throws Exception {

        final var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);

        try (final var query = this.sql.prepareStatement("""
            SELECT 1 FROM performance_schema.data_locks
            WHERE OBJECT_SCHEMA = DATABASE() AND OBJECT_NAME = 'mwe_history_gate'
              AND LOCK_STATUS = 'WAITING' LIMIT 1
            """)) {

            while (System.nanoTime() < deadline) {

                try (final var result = query.executeQuery()) {
                    if (result.next()) {
                        return;
                    }
                }

                Thread.sleep(10);
            }
        }

        throw new AssertionError("Cutoff did not wait for the earlier wallet event.");
    }

    @Test
    void failedHubUpdateRollsBackTheEntireMySqlSettlement() throws Exception {

        final var a = new WalletId(851);
        final var b = new WalletId(852);
        final var opening = new SettlementWindowId(850);
        final var closing = new SettlementWindowId(851);
        final var settlement = this.mysql.settlement();
        final var operations = this.mysql.liquidity();
        final var database = this.mysqlSettings.connection();

        fund(this.mysql, a, ONE);
        this.mysql.account().create(b, null, null, null);
        settlement.cutoff(opening);
        operations.commit(operations.reserve(a, b, ONE, null, null, null));
        settlement.cutoff(closing);

        try (final var writer = DriverManager.getConnection(database.url(), database.username(), database.password());
             final var statement = writer.createStatement()) {

            statement.execute("""
                CREATE TRIGGER fail_hub_update BEFORE UPDATE ON mwe_hub_settlement
                FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Injected Hub update failure'
                """);

            try {

                final var failure = assertThrows(DataAccessException.class,
                    () -> settlement.settlePayable(a, opening, closing, ONE));

                assertTrue(failure.getMostSpecificCause().getMessage().contains("Injected Hub update failure"));
            } finally {
                statement.execute("DROP TRIGGER fail_hub_update");
            }

            try (final var row = statement.executeQuery(
                "SELECT COUNT(*) FROM mwe_wallet_history WHERE wallet_id = 851 AND settled_position <> 0")) {

                assertTrue(row.next());
                assertEquals(0, row.getInt(1));
            }
        }

        assertThrows(SettlementNotFoundException.class, () -> settlement.lookupSettlement(a, closing));
        assertEquals(ZERO, this.mysql.position().balance(a).settledPosition());

        settlement.settlePayable(a, opening, closing, ONE);
        settlement.settleReceivable(b, opening, closing, ONE);

        assertTrue(settlement.reconcile(opening, closing, List.of(a, b)).reconciled());
    }

    @Test
    void balancedHubCannotHideMissingSettlementPostings() throws Exception {

        WalletSettlementScenarios.missingOffsettingPair(this.mysql);
        WalletSettlementScenarios.missingOffsettingPair(this.tiger);
    }

    @Test
    void overlappingRequestsCannotSettleTheSameObligationTwice() throws Exception {

        WalletSettlementScenarios.overlappingRequests(this.mysql);
        WalletSettlementScenarios.overlappingRequests(this.tiger);
    }

    @Test
    void settlementOffsetsAreIndependentOfNewPaymentsAndSpentReceipts() throws Exception {

        WalletSettlementScenarios.delayedWindows(this.mysql);
        WalletSettlementScenarios.delayedWindows(this.tiger);
    }

    @Test
    void validatesSettlementAgainstImmutableWindowPositions() throws Exception {

        WalletSettlementScenarios.validation(this.mysql);
        WalletSettlementScenarios.validation(this.tiger);
    }

    @Test
    void concurrentSettlementRetriesRecoverOriginalReceiptAfterReopen() throws Exception {

        final var settings = new TigerBeetleWalletOperationEngine.WalletDbSettings(
            BigInteger.ZERO, List.of(System.getProperty("tigerbeetle.emptyReplica")), LEDGER);

        try (final var mysqlPeer = new MySqlWalletOperationEngine(this.mysqlSettings);
             final var tigerPeer = new TigerBeetleWalletOperationEngine(settings)) {

            final var sqlReceipt = WalletSettlementScenarios.concurrentRetries(this.mysql, mysqlPeer);
            final var tigerReceipt = WalletSettlementScenarios.concurrentRetries(this.tiger, tigerPeer);

            try (final var mysqlReader = new MySqlWalletOperationEngine(this.mysqlSettings);
                 final var tigerReader = new TigerBeetleWalletOperationEngine(settings)) {

                assertEquals(sqlReceipt, mysqlReader.settlement().lookupSettlement(
                    sqlReceipt.walletId(), sqlReceipt.currentWindowId()));
                assertEquals(tigerReceipt, tigerReader.settlement().lookupSettlement(
                    tigerReceipt.walletId(), tigerReceipt.currentWindowId()));
            }
        }

        try (final var statement = this.sql.createStatement();
             final var row = statement.executeQuery("SELECT debits_posted, credits_posted FROM mwe_hub_settlement")) {

            assertTrue(row.next());
            assertEquals(row.getBigDecimal(1), row.getBigDecimal(2));
            assertTrue(row.getBigDecimal(1).compareTo(ONE) >= 0);
        }

        final var hub = this.inspector.lookupAccounts(new IdBatch(UInt128.asBytes(AccountIds.hubSettlement(LEDGER))));

        assertTrue(hub.next());
        assertEquals(hub.getDebitsPosted(), hub.getCreditsPosted());
        assertTrue(hub.getDebitsPosted().signum() > 0);
    }

    @Test
    void historicalBalancesAndOverlappingWindows() throws Exception {

        WalletWindowScenarios.historicalBalances(this.mysql);
        WalletWindowScenarios.historicalBalances(this.tiger);
    }

    @Test
    void concurrentRequestsRecoverOneCutoff() throws Exception {

        WalletWindowScenarios.duplicateCutoffs(this.mysql);
        WalletWindowScenarios.duplicateCutoffs(this.tiger);
    }

    @Test
    void paymentsReconcileAtEveryConcurrentCutoff() throws Exception {

        WalletWindowScenarios.concurrentPayments(this.mysql);
        WalletWindowScenarios.concurrentPayments(this.tiger);
    }

    @Test
    void comparesBalancesAtEachPaymentStage() throws Exception {

        final var source = new WalletId(1);
        final var destination = new WalletId(2);
        final var amount = new BigDecimal("0.3125");

        final var mysqlStages = this.payment(this.mysql, source, destination, amount);
        final var tigerStages = this.payment(this.tiger, source, destination, amount);

        assertEquals(mysqlStages, tigerStages);
        assertEquals(List.of(
            new Balance(ONE, ONE, amount, ZERO),
            new Balance(ZERO, ZERO, ZERO, ZERO),
            new Balance(ONE, ONE.subtract(amount), ZERO, amount.negate()),
            new Balance(ZERO, amount, ZERO, amount),
            new Balance(amount.subtract(UNIT), ZERO, ZERO, amount)), tigerStages);
    }

    private List<Balance> payment(final WalletOperationEngine engine, final WalletId source,
                                  final WalletId destination, final BigDecimal amount) throws Exception {

        final var operations = engine.liquidity();
        final var stages = new ArrayList<Balance>();

        engine.account().create(source, "source", null, null);
        engine.account().create(destination, "destination", null, null);

        assertThrows(DuplicateWalletIdException.class, () -> engine.account().create(source, null, null, null));
        assertThrows(InsufficientCashException.class, () -> operations.allocate(source, ONE, null, null, null));

        final var deposit = operations.deposit(source, ONE.add(ONE), null, null, null);

        assertEquals(ZERO, deposit.previousBalance());
        assertEquals(ONE.add(ONE), deposit.currentBalance());
        assertNotNull(deposit.actionAt());

        operations.allocate(source, ONE, null, null, null);

        assertThrows(WalletIdNotFoundException.class,
            () -> operations.reserve(source, new WalletId(999), ONE, null, null, null));

        final var id = operations.reserve(source, destination, amount, null, null, null);

        assertThrows(InsufficientLiquidityException.class, () -> operations.release(source, ONE));
        assertThrows(InsufficientLiquidityException.class, () -> operations.release(destination, UNIT));

        stages.add(this.balance(engine, source));
        stages.add(this.balance(engine, destination));

        assertThrows(InvalidReservationException.class, () -> operations.lookupCommittedTransfer(id));

        operations.commit(id);

        final var receipt = operations.lookupCommittedTransfer(id);

        assertEquals(id, receipt.reservationId());
        assertEquals(source, receipt.source());
        assertEquals(destination, receipt.destination());
        assertEquals(0, amount.compareTo(receipt.amount()));
        assertEquals(receipt, operations.lookupCommittedTransfer(id));
        assertThrows(InvalidReservationException.class, () -> operations.commit(id));

        stages.add(this.balance(engine, source));
        stages.add(this.balance(engine, destination));

        operations.release(destination, amount);

        final var withdrawal = operations.withdraw(destination, UNIT, null, null, null);

        assertEquals(amount, withdrawal.previousBalance());
        assertEquals(amount.subtract(UNIT), withdrawal.currentBalance());

        stages.add(this.balance(engine, destination));

        return stages;
    }

    @Test
    void rejectsInvalidInstructionsBeforePosting() throws Exception {

        final var wallet = new WalletId(9);
        final var destination = new WalletId(10);

        for (final var engine : List.<WalletOperationEngine>of(this.mysql, this.tiger)) {

            final var operations = engine.liquidity();

            fund(engine, wallet, ONE);
            engine.account().create(destination, null, null, null);

            assertThrows(IllegalArgumentException.class,
                () -> operations.reserve(wallet, wallet, UNIT, null, null, null));

            for (final var amount : List.of(ZERO, UNIT.negate(), new BigDecimal("0.00001"), new BigDecimal("1E30"))) {

                assertThrows(IllegalArgumentException.class, () -> operations.deposit(wallet, amount, null, null, null));
                assertThrows(IllegalArgumentException.class, () -> operations.withdraw(wallet, amount, null, null, null));
                assertThrows(IllegalArgumentException.class, () -> operations.allocate(wallet, amount, null, null, null));
                assertThrows(IllegalArgumentException.class, () -> operations.release(wallet, amount));
                assertThrows(IllegalArgumentException.class,
                    () -> operations.reserve(wallet, destination, amount, null, null, null));
            }

            assertEquals(new Balance(ZERO, ONE, ZERO, ZERO), this.balance(engine, wallet));
        }
    }

    @Test
    void rejectsOverLimitCreditsWithoutMovingFunds() throws Exception {

        final var wallet = new WalletId(3);
        final var maximum = new BigDecimal("999999999999999999999999999999.9999");

        for (final var engine : List.<WalletOperationEngine>of(this.mysql, this.tiger)) {

            final var operations = engine.liquidity();

            engine.account().create(wallet, null, null, null);
            operations.deposit(wallet, maximum, null, null, null);
            operations.allocate(wallet, UNIT, null, null, null);
            operations.deposit(wallet, UNIT, null, null, null);

            assertThrows(CashBalanceLimitExceededException.class, () -> operations.release(wallet, UNIT));
            assertThrows(CashBalanceLimitExceededException.class,
                () -> operations.deposit(wallet, UNIT, null, null, null));
            assertEquals(new Balance(maximum, UNIT, ZERO, ZERO), this.balance(engine, wallet));
        }
    }

    @Test
    void competingReservationsAndRepeatedCommitsCannotOverspend() throws Exception {

        final var source = new WalletId(4);
        final var destination = new WalletId(5);
        final var budget = new BigDecimal("16.0000");

        for (final var engine : List.<WalletOperationEngine>of(this.mysql, this.tiger)) {

            final var operations = engine.liquidity();

            fund(engine, source, budget);
            engine.account().create(destination, null, null, null);

            final var attempts = new ArrayList<Callable<WalletOperationId>>();

            for (var index = 0; index < 64; index++) {
                attempts.add(() -> {
                    try {
                        return operations.reserve(source, destination, ONE, null, null, null);
                    } catch (final InsufficientLiquidityException exception) {
                        return null;
                    }
                });
            }

            final var accepted = race(attempts);

            assertEquals(16, accepted.size());
            assertEquals(16, new HashSet<>(accepted).size());
            assertEquals(new Balance(ZERO, budget, budget, ZERO), this.balance(engine, source));

            final var commits = new ArrayList<Callable<WalletOperationId>>();

            for (final var id : accepted) {

                final Callable<WalletOperationId> commit = () -> {
                    try {
                        operations.commit(id);
                        return id;
                    } catch (final InvalidReservationException exception) {
                        return null;
                    }
                };

                commits.add(commit);
                commits.add(commit);
            }

            final var winners = race(commits);

            assertEquals(accepted.size(), winners.size());
            assertEquals(new HashSet<>(accepted), new HashSet<>(winners));
            assertEquals(new Balance(ZERO, ZERO, ZERO, budget.negate()), this.balance(engine, source));
            assertEquals(new Balance(ZERO, budget, ZERO, budget), this.balance(engine, destination));
        }
    }

    @Test
    void circularTransfersConserveFundsAndClearAllReservations() throws Exception {

        final var rounds = Integer.getInteger("wallet.test.rounds", 100);
        final var wallets = List.of(new WalletId(6), new WalletId(7), new WalletId(8));
        final var amount = new BigDecimal("10.1234");
        final var budget = amount.multiply(BigDecimal.valueOf(rounds));

        assertTrue(rounds > 0);

        for (final var engine : List.<WalletOperationEngine>of(this.mysql, this.tiger)) {

            final var workers = new ArrayList<Callable<List<WalletOperationId>>>();

            for (var index = 0; index < wallets.size(); index++) {

                final var source = wallets.get(index);
                final var destination = wallets.get((index + 1) % wallets.size());

                fund(engine, source, budget);

                workers.add(() -> {

                    final var ids = new ArrayList<WalletOperationId>();

                    for (var round = 0; round < rounds; round++) {

                        final var id = engine.liquidity().reserve(source, destination, amount, null, null, null);

                        engine.liquidity().commit(id);
                        ids.add(id);
                    }

                    return ids;
                });
            }

            final var results = race(workers);

            assertEquals((long) rounds * wallets.size(), results.stream().flatMap(List::stream).distinct().count());

            for (final var wallet : wallets) {
                assertEquals(new Balance(ZERO, budget, ZERO, ZERO), this.balance(engine, wallet));
            }
        }
    }

    private static void fund(final WalletOperationEngine engine, final WalletId wallet,
                             final BigDecimal amount) throws Exception {

        engine.account().create(wallet, null, null, null);
        engine.liquidity().deposit(wallet, amount, null, null, null);
        engine.liquidity().allocate(wallet, amount, null, null, null);
    }

    private static <T> List<T> race(final List<Callable<T>> tasks) throws Exception {

        final var start = new CountDownLatch(1);
        final var futures = new ArrayList<Future<T>>();
        final var accepted = new ArrayList<T>();

        try (final var executor = Executors.newVirtualThreadPerTaskExecutor()) {

            for (final var task : tasks) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }

            start.countDown();

            for (final var future : futures) {

                final var result = future.get();

                if (result != null) {
                    accepted.add(result);
                }
            }
        }

        return accepted;
    }

    private Balance balance(final WalletOperationEngine engine, final WalletId wallet) throws Exception {

        if (engine == this.mysql) {
            return this.mysqlBalance(wallet);
        }

        final var cash = this.account(AccountIds.cash(wallet, LEDGER));
        final var liquidity = this.account(AccountIds.liquidity(wallet, LEDGER));
        final var position = this.account(AccountIds.position(wallet, LEDGER));

        return new Balance(cash.posted(), liquidity.posted(), liquidity.reserved(), position.posted().negate());
    }

    private Balance mysqlBalance(final WalletId wallet) throws Exception {

        try (final var statement = this.sql.prepareStatement(
            "SELECT cash, liquidity, reserved, position FROM mwe_wallet WHERE wallet_id = ?")) {

            statement.setLong(1, wallet.getId());

            try (final var row = statement.executeQuery()) {

                assertTrue(row.next());

                return new Balance(row.getBigDecimal(1), row.getBigDecimal(2),
                    row.getBigDecimal(3), row.getBigDecimal(4).negate());
            }
        }
    }

    private Account account(final BigInteger id) throws InterruptedException {

        final var accounts = this.inspector.lookupAccounts(new IdBatch(UInt128.asBytes(id)));

        assertTrue(accounts.next());

        return new Account(Amounts.fromUnits(accounts.getCreditsPosted().subtract(accounts.getDebitsPosted())),
            Amounts.fromUnits(accounts.getDebitsPending()));
    }

    private record Account(BigDecimal posted, BigDecimal reserved) { }

    private record Balance(BigDecimal cash, BigDecimal liquidity, BigDecimal reserved, BigDecimal position) { }
}
