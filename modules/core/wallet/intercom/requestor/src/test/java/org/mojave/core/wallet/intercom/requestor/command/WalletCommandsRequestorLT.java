package org.mojave.core.wallet.intercom.requestor.command;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mojave.core.wallet.contract.command.liquidity.AllocateLiquidityCommand;
import org.mojave.core.wallet.contract.command.transfer.CommitTransferCommand;
import org.mojave.core.wallet.contract.command.account.CreateWalletCommand;
import org.mojave.core.wallet.contract.command.cash.DepositCashCommand;
import org.mojave.core.wallet.contract.command.transfer.ReserveTransferCommand;
import org.mojave.core.wallet.intercom.requestor.WalletIntercomRequestorTestConfiguration;
import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.wallet.WalletOwnerId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(SpringExtension.class)
@ContextConfiguration(
    classes = {
        WalletIntercomRequestorTestConfiguration.class})
@DisplayName("Wallet Commands Requestor Load Test")
public class WalletCommandsRequestorLT {

    private static final Logger LOGGER = LoggerFactory.getLogger(WalletCommandsRequestorLT.class);

    private static final BigDecimal ZERO = new BigDecimal("0.0000");

    private static final BigDecimal CASH = new BigDecimal("2000000.9800");

    private static final BigDecimal LIQUIDITY = new BigDecimal("1500000.0300");

    private static final BigDecimal AMOUNT = new BigDecimal("10.13");

    @Autowired
    private AllocateLiquidityCommand allocateLiquidityCommand;

    @Autowired
    private CommitTransferCommand commitTransferCommand;

    @Autowired
    private CreateWalletCommand createWalletCommand;

    @Autowired
    private DepositCashCommand depositCashCommand;

    @Autowired
    private ReserveTransferCommand reserveTransferCommand;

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
                    assertEquals(
                        LIQUIDITY, row.getBigDecimal("liquidity"),
                        "Liquidity " + wallet);
                    assertEquals(
                        ZERO, row.getBigDecimal("reserved"),
                        "Reserved " + wallet);
                    assertEquals(
                        ZERO, row.getBigDecimal("position"),
                        "Position " + wallet);
                }
            }
        }
    }

    @Test
    @DisplayName("Concurrent circular transfers preserve each wallet balance")
    public void circularTransfers() throws Exception {

        final var rounds = Integer.getInteger("wallet.load.rounds", 100_000);

        assertTrue(rounds > 0);

        try (
            final var connection = DriverManager.getConnection(
                System.getenv("MYSQL_WALLET_DB_URL"), System.getenv("MYSQL_WALLET_DB_USER"),
                System.getenv("MYSQL_WALLET_DB_PASSWORD"))) {

            connection.setAutoCommit(false);
            connection.setReadOnly(true);
            connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);

            final var suffix = UUID.randomUUID().toString();
            final var wallet1 = this.createWallet(1, suffix);
            final var wallet2 = this.createWallet(2, suffix);
            final var wallet3 = this.createWallet(3, suffix);
            final var wallets = List.of(wallet1, wallet2, wallet3);

            assertBalances(connection, wallets);

            final var workers = List.of(
                this.transfers(wallet1, wallet2, rounds), this.transfers(wallet2, wallet3, rounds),
                this.transfers(wallet3, wallet1, rounds));

            try (final var executor = Executors.newFixedThreadPool(workers.size())) {

                final var start = System.nanoTime();
                final var results = executor.invokeAll(workers);
                final var elapsed = System.nanoTime() - start;

                for (final var result : results) {
                    result.get();
                }

                final var count = (long) rounds * workers.size();

                LOGGER.info(
                    "{} transfers in {} ms ({} transfers/sec)", count,
                    elapsed / 1_000_000.0, Math.round(count * 1_000_000_000.0 / elapsed));
            }

            assertBalances(connection, wallets);
            assertCommitted(connection, wallet1, wallet2, rounds);
            assertCommitted(connection, wallet2, wallet3, rounds);
            assertCommitted(connection, wallet3, wallet1, rounds);
        }
    }

    private WalletId createWallet(final int number, final String suffix) {

        final var name = "wallet" + number;
        final var wallet = this.createWalletCommand.execute(
            new CreateWalletCommand.Input(
                new WalletOwnerId(710_000L + number), Currency.USD, name,
                name + "-" + suffix));

        final var walletId = wallet.walletId();

        this.depositCashCommand.execute(
            new DepositCashCommand.Input(
                walletId, Currency.USD, CASH.add(LIQUIDITY), null, null, null));

        this.allocateLiquidityCommand.execute(
            new AllocateLiquidityCommand.Input(
                walletId, Currency.USD, LIQUIDITY, null, null, null));

        return walletId;
    }

    private Callable<Void> transfers(final WalletId payer, final WalletId payee, final int rounds) {

        return () -> {

            for (var i = 0; i < rounds; i++) {

                final var reservation = this.reserveTransferCommand.execute(
                    new ReserveTransferCommand.Input(
                        payer, payee, Currency.USD, AMOUNT, null, null,
                        null));

                final var commit = this.commitTransferCommand.execute(
                    new CommitTransferCommand.Input(reservation.walletUpdateId()));

                assertEquals(reservation.walletUpdateId(), commit.walletUpdateId());
            }

            return null;
        };
    }

}
