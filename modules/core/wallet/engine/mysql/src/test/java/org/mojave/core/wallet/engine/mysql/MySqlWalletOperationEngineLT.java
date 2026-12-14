package org.mojave.core.wallet.engine.mysql;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mojave.component.misc.handy.Snowflake;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.engine.mysql.MySqlWalletOperationEngine.WalletDbSettings;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MySqlWalletOperationEngineLT {

    private static final Logger LOGGER = LoggerFactory.getLogger(MySqlWalletOperationEngineLT.class);

    private static final BigDecimal ZERO = new BigDecimal("0.0000");

    private static final BigDecimal CASH = new BigDecimal("2000000.9876");

    private static final BigDecimal LIQUIDITY = new BigDecimal("1500000.0125");

    private static final BigDecimal AMOUNT = new BigDecimal("10.1234");

    @Test
    @DisplayName("Measure concurrent reserve and commit operations on three wallets")
    public void circularTransfers() throws Exception {

        final var rounds = Integer.getInteger("wallet.load.rounds", 100_000);

        assertTrue(rounds > 0);

        final var database = new WalletDbSettings.Connection(
            System.getenv("MYSQL_WALLET_DB_URL"), System.getenv("MYSQL_WALLET_DB_USER"),
            System.getenv("MYSQL_WALLET_DB_PASSWORD"), 30_000, 5_000, 1_800_000, 600_000, 300_000);

        final var engine = new MySqlWalletOperationEngine(
            new WalletDbSettings(database, new WalletDbSettings.Pool("wallet-load", 3, 3)));

        final var wallet1 = createWallet(engine, "wallet1");
        final var wallet2 = createWallet(engine, "wallet2");
        final var wallet3 = createWallet(engine, "wallet3");
        final var wallets = List.of(wallet1, wallet2, wallet3);

        final var workers = List.of(
            transfers(engine.liquidity(), wallet1, wallet2, rounds),
            transfers(engine.liquidity(), wallet2, wallet3, rounds),
            transfers(engine.liquidity(), wallet3, wallet1, rounds));

        try (final var connection = DriverManager.getConnection(
            database.url(), database.username(), database.password())) {

            connection.setAutoCommit(false);
            connection.setReadOnly(true);
            connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);

            assertBalances(connection, wallets);

            try (final var executor = Executors.newFixedThreadPool(workers.size())) {

                final var start = System.nanoTime();
                final var results = executor.invokeAll(workers);
                final var elapsed = System.nanoTime() - start;

                for (final var result : results) {
                    result.get();
                }

                final var count = (long) rounds * workers.size();

                LOGGER.info("{} transfers in {} ms ({} transfers/sec)",
                    count, elapsed / 1_000_000.0, Math.round(count * 1_000_000_000.0 / elapsed));
            }

            assertBalances(connection, wallets);
            assertCommitted(connection, wallet1, wallet2, rounds);
            assertCommitted(connection, wallet2, wallet3, rounds);
            assertCommitted(connection, wallet3, wallet1, rounds);
        }
    }

    private static WalletId createWallet(final WalletOperationEngine engine, final String name)
        throws Exception {

        final var wallet = new WalletId(Snowflake.get().nextId());

        engine.account().create(wallet, name, name, null);
        engine.liquidity().deposit(wallet, CASH.add(LIQUIDITY), null, null, null);
        engine.liquidity().allocate(wallet, LIQUIDITY, null, null, null);

        return wallet;
    }

    private static Callable<Void> transfers(final WalletOperationEngine.LiquidityOperations liquidity,
                                            final WalletId payer, final WalletId payee,
                                            final int rounds) {

        return () -> {

            for (var i = 0; i < rounds; i++) {

                final var reservation = liquidity.reserve(payer, payee, AMOUNT, null, null, null);

                liquidity.commit(reservation);
            }

            return null;
        };
    }

    private static void assertCommitted(final Connection connection, final WalletId payer,
                                        final WalletId payee, final int rounds) throws SQLException {

        try (final var statement = connection.prepareStatement("""
            SELECT COUNT(*) FROM mwe_transfer_reservation
            WHERE source_wallet_id = ? AND destination_wallet_id = ?
              AND amount = ? AND committed_at IS NOT NULL
            """)) {

            statement.setLong(1, payer.getId());
            statement.setLong(2, payee.getId());
            statement.setBigDecimal(3, AMOUNT);

            try (final var row = statement.executeQuery()) {

                assertTrue(row.next());
                assertEquals(rounds, row.getInt(1), payer + " -> " + payee);
            }
        }
    }

    private static void assertBalances(final Connection connection, final List<WalletId> wallets)
        throws SQLException {

        try (final var statement = connection.prepareStatement("""
            SELECT cash, liquidity, reserved, position
            FROM mwe_wallet
            WHERE wallet_id = ?
            """)) {

            for (final var wallet : wallets) {

                statement.setLong(1, wallet.getId());

                try (final var row = statement.executeQuery()) {

                    assertTrue(row.next(), "Missing wallet " + wallet.getId());

                    assertEquals(CASH, row.getBigDecimal("cash"), "Cash " + wallet);
                    assertEquals(LIQUIDITY, row.getBigDecimal("liquidity"), "Liquidity " + wallet);
                    assertEquals(ZERO, row.getBigDecimal("reserved"), "Reserved " + wallet);
                    assertEquals(ZERO, row.getBigDecimal("position"), "Position " + wallet);
                }
            }
        }
    }

}
