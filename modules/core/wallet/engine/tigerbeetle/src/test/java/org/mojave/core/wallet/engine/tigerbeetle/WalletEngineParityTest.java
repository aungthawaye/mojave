package org.mojave.core.wallet.engine.tigerbeetle;

import org.mojave.core.wallet.contract.command.position.CutoffId;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CutoffReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CutoffPositionReceipt;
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
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.ReservedTransfer;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashBalanceLimitExceededException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.DuplicateWalletIdException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientCashException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientLiquidityException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InvalidReservationException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.engine.mysql.MySqlWalletOperationEngine;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.support.Amounts;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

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

        final var id = operations.newReservationId();
        final var reservation = new ReservedTransfer(id, source, destination, amount);

        operations.reserve(reservation, null, null, null);

        assertThrows(InsufficientLiquidityException.class, () -> operations.release(source, ONE));
        assertThrows(InsufficientLiquidityException.class, () -> operations.release(destination, UNIT));

        stages.add(this.balance(engine, source));
        stages.add(this.balance(engine, destination));

        assertThrows(InvalidReservationException.class, () -> operations.lookupCommittedTransfer(id));

        final var receipt = operations.commitReserved(reservation);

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
    void mysqlReservationsAndCommitsShareWalletLockOrder() throws Exception {

        final var source = new WalletId(13);
        final var destination = new WalletId(14);
        final var workerCount = 30;
        final var perWorker = 100;
        final var budget = ONE.multiply(BigDecimal.valueOf(workerCount * perWorker));

        fund(this.mysql, source, budget);
        this.mysql.account().create(destination, null, null, null);

        final var operations = this.mysql.liquidity();
        final var workers = new ArrayList<Callable<Integer>>();

        // Overlap new reservation inserts with commits on the same two wallets.
        for (var worker = 0; worker < workerCount; worker++) {

            workers.add(() -> {

                for (var round = 0; round < perWorker; round++) {

                    final var id = operations.reserve(source, destination, ONE, null, null, null);

                    assertEquals(id, operations.commit(id).reservationId());
                }

                return perWorker;
            });
        }

        assertEquals(workerCount, race(workers).size());
        assertEquals(new Balance(ZERO, ZERO, ZERO, budget.negate()), this.balance(this.mysql, source));
        assertEquals(new Balance(ZERO, budget, ZERO, budget), this.balance(this.mysql, destination));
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

    @Test
    void independentEnginesCloseWindowsAndReplayAfterRestart() throws Exception {

        final var url = "jdbc:mysql://127.0.0.1:" + System.getenv("WALLET_TEST_MYSQL_PORT") +
            "/wallet_cutoff_test?allowPublicKeyRetrieval=true&sslMode=DISABLED";
        final var mysqlConfig = new MySqlWalletOperationEngine.WalletDbSettings(
            new MySqlWalletOperationEngine.WalletDbSettings.Connection(
                url, "root", System.getenv("WALLET_TEST_MYSQL_PASSWORD"), 30_000, 5_000, 1_800_000, 600_000, 300_000),
            new MySqlWalletOperationEngine.WalletDbSettings.Pool("cutoff-parity", 1, 5));
        final var tigerConfig = new TigerBeetleWalletOperationEngine.WalletDbSettings(
            BigInteger.ZERO, List.of(System.getProperty("tigerbeetle.emptyReplica")), 945);

        final List<CutoffReceipt> mysqlReceipts;
        final List<CutoffReceipt> tigerReceipts;

        try (final var sqlEngine = new MySqlWalletOperationEngine(mysqlConfig);
             final var tigerEngine = new TigerBeetleWalletOperationEngine(tigerConfig)) {

            mysqlReceipts = cutoffWindows(sqlEngine);
            tigerReceipts = cutoffWindows(tigerEngine);

            for (var index = 0; index < mysqlReceipts.size(); index++) {

                final var expected = mysqlReceipts.get(index);
                final var actual = tigerReceipts.get(index);

                assertEquals(expected.cutoffId(), actual.cutoffId());
                assertEquals(expected.previousCutoffId(), actual.previousCutoffId());
                assertEquals(expected.positions(), actual.positions());
                assertEquals(expected.totalPayable(), actual.totalPayable());
                assertEquals(expected.totalReceivable(), actual.totalReceivable());
            }
        }

        try (final var sqlEngine = new MySqlWalletOperationEngine(mysqlConfig);
             final var tigerEngine = new TigerBeetleWalletOperationEngine(tigerConfig)) {

            verifyReplay(sqlEngine, mysqlReceipts);
            verifyReplay(tigerEngine, tigerReceipts);
        }
    }

    private static List<CutoffReceipt> cutoffWindows(final WalletOperationEngine engine) throws Exception {

        final var a = new WalletId(1);
        final var b = new WalletId(2);
        final var c = new WalletId(3);
        final var amount = new BigDecimal("100.0000");
        final var partial = new BigDecimal("40.0000");
        final var closing = amount.subtract(partial);

        fund(engine, a, amount);
        engine.account().create(b, null, null, null);

        final var payment = engine.liquidity().reserve(a, b, amount, null, null, null);
        engine.liquidity().commit(payment);

        final var reverse = engine.liquidity().reserve(b, a, partial, null, null, null);
        final var first = engine.position().cutoff(new CutoffId(90));

        assertEquals(null, first.previousCutoffId());
        assertEquals(amount, first.totalPayable());
        assertEquals(List.of(
            new CutoffPositionReceipt(a, ZERO, amount.negate(), amount, ZERO),
            new CutoffPositionReceipt(b, ZERO, amount, ZERO, amount)), first.positions());

        engine.account().create(c, null, null, null);
        engine.liquidity().commit(reverse);

        final var second = engine.position().cutoff(new CutoffId(10));

        assertEquals(first.cutoffId(), second.previousCutoffId());
        assertEquals(partial, second.totalPayable());
        assertEquals(partial, second.totalReceivable());
        assertEquals(List.of(
            new CutoffPositionReceipt(a, amount.negate(), closing.negate(), ZERO, partial),
            new CutoffPositionReceipt(b, amount, closing, partial, ZERO),
            new CutoffPositionReceipt(c, ZERO, ZERO, ZERO, ZERO)), second.positions());

        return List.of(first, second);
    }

    private static void verifyReplay(final WalletOperationEngine engine, final List<CutoffReceipt> receipts)
        throws Exception {

        for (final var receipt : receipts) {
            assertEquals(receipt, engine.position().cutoff(receipt.cutoffId()));
        }

        final Callable<CutoffReceipt> first = () -> engine.position().cutoff(new CutoffId(5));
        final Callable<CutoffReceipt> second = () -> engine.position().cutoff(new CutoffId(80));
        final var results = race(List.of(first, second, first));

        assertEquals(results.getFirst(), results.getLast());

        final var a = results.getFirst();
        final var b = results.get(1);
        final var last = receipts.getLast().cutoffId();

        assertTrue((last.equals(a.previousCutoffId()) && a.cutoffId().equals(b.previousCutoffId())) ||
            (last.equals(b.previousCutoffId()) && b.cutoffId().equals(a.previousCutoffId())));
        assertEquals(ZERO, a.totalPayable());
        assertEquals(ZERO, b.totalReceivable());
    }

    @Test
    void cutoffDuringCommitIsBalancedAndRepeatable() throws Exception {

        final var from = new WalletId(11);
        final var to = new WalletId(12);
        final var cutoff = new CutoffId(101);

        for (final var engine : List.<WalletOperationEngine>of(this.mysql, this.tiger)) {

            fund(engine, from, ONE);
            engine.account().create(to, null, null, null);

            final var pending = engine.liquidity().reserve(from, to, ONE, null, null, null);
            final Callable<CutoffReceipt> capture = () -> engine.position().cutoff(cutoff);
            final Callable<CutoffReceipt> commit = () -> {

                engine.liquidity().commit(pending);

                return null;
            };

            final var snapshots = race(List.of(capture, commit, capture));
            final var original = snapshots.getFirst();

            assertEquals(original, snapshots.getLast());
            assertEquals(original, engine.position().cutoff(cutoff));
            assertEquals(ZERO, original.positions().stream().map(CutoffPositionReceipt::closingPosition).reduce(ZERO, BigDecimal::add));

            final var pair = original.positions().stream()
                .filter(row -> row.walletId().equals(from) || row.walletId().equals(to))
                .map(CutoffPositionReceipt::closingPosition).toList();

            assertTrue(pair.equals(List.of(ZERO, ZERO)) || pair.equals(List.of(ONE.negate(), ONE)));
        }
    }

    @Test
    void cutoffIncludesEveryWalletAcrossAccountPages() throws Exception {

        final var id = new CutoffId(102);

        for (final var engine : List.<WalletOperationEngine>of(this.mysql, this.tiger)) {

            final var wallets = new ArrayList<WalletId>();

            for (var index = 0; index < 513; index++) {

                final var wallet = new WalletId(10000 + index);
                engine.account().create(wallet, null, null, null);
                wallets.add(wallet);
            }

            final var snapshot = engine.position().cutoff(id);
            final var entries = snapshot.positions().stream()
                .filter(row -> row.walletId().getId() >= 10000).toList();

            assertEquals(wallets, entries.stream().map(CutoffPositionReceipt::walletId).toList());
            assertTrue(entries.stream().allMatch(row -> row.closingPosition().signum() == 0));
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
