package org.mojave.core.wallet.intercom.requestor.command;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mojave.core.wallet.contract.command.liquidity.AllocateLiquidityCommand;
import org.mojave.core.wallet.contract.command.transfer.CommitTransferCommand;
import org.mojave.core.wallet.contract.command.account.CreateWalletCommand;
import org.mojave.core.wallet.contract.command.cash.DepositCashCommand;
import org.mojave.core.wallet.contract.command.transfer.ReserveTransferCommand;
import org.mojave.core.wallet.contract.query.position.PositionHistoryQuery;
import org.mojave.core.wallet.contract.query.position.WalletBalanceQuery;
import org.mojave.core.wallet.intercom.requestor.assertion.WalletAssertions.Transfers;
import org.mojave.core.wallet.intercom.requestor.WalletIntercomRequestorTestConfiguration;
import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.wallet.WalletOwnerId;
import org.mojave.scheme.rule.identifier.wallet.EngineOperationId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mojave.core.wallet.intercom.requestor.assertion.WalletAssertions.assertBalance;
import static org.mojave.core.wallet.intercom.requestor.assertion.WalletAssertions.assertHistory;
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

    @Autowired
    private WalletBalanceQuery walletBalanceQuery;

    @Autowired
    private PositionHistoryQuery positionHistoryQuery;

    private void assertBalances(final List<WalletId> wallets) {

        for (final var wallet : wallets) {
            assertBalance(this.walletBalanceQuery, wallet, CASH, LIQUIDITY, ZERO, ZERO);
        }
    }

    @Test
    @DisplayName("Concurrent circular transfers preserve each wallet balance")
    public void circularTransfers() throws Exception {

        final var rounds = Integer.getInteger("wallet.load.rounds", 100_000);

        final var workerCount = Integer.getInteger("wallet.load.workers", 3);

        assertTrue(rounds > 0);
        assertTrue(workerCount > 0 && workerCount % 3 == 0, "Use equal worker counts on all three routes.");
        assertTrue(rounds >= workerCount / 3, "Each worker needs at least one transfer.");

        final var suffix = UUID.randomUUID().toString();
        final var wallet1 = this.createWallet(1, suffix);
        final var wallet2 = this.createWallet(2, suffix);
        final var wallet3 = this.createWallet(3, suffix);
        final var wallets = List.of(wallet1, wallet2, wallet3);

        this.assertBalances(wallets);

        final var workers = new ArrayList<Callable<Transfers>>(workerCount);
        final var workersPerRoute = workerCount / 3;

        // Keep the transfer count constant when comparing concurrency levels.
        for (var i = 0; i < workersPerRoute; i++) {

            final var count = rounds / workersPerRoute + (i < rounds % workersPerRoute ? 1 : 0);

            workers.add(this.transfers(wallet1, wallet2, count));
            workers.add(this.transfers(wallet2, wallet3, count));
            workers.add(this.transfers(wallet3, wallet1, count));
        }

        final var routes = new ArrayList<Transfers>(workerCount);

        try (final var executor = Executors.newFixedThreadPool(workers.size())) {

            final var start = System.nanoTime();
            final var results = executor.invokeAll(workers);
            final var elapsed = System.nanoTime() - start;

            for (final var result : results) {
                routes.add(result.get());
            }

            final var count = (long) rounds * 3;

            LOGGER.info(
                "{} transfers in {} ms ({} transfers/sec), {} workers", count,
                elapsed / 1_000_000.0, Math.round(count * 1_000_000_000.0 / elapsed), workerCount);
        }

        this.assertBalances(wallets);

        for (final var wallet : wallets) {

            final var expected = routes.stream()
                                       .filter(route -> wallet.equals(route.source()) ||
                                                        wallet.equals(route.destination()))
                                       .toArray(Transfers[]::new);

            assertHistory(this.positionHistoryQuery, wallet, expected);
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

    private Callable<Transfers> transfers(final WalletId payer, final WalletId payee, final int rounds) {

        return () -> {

            final var ids = new ArrayList<EngineOperationId>(rounds);

            for (var i = 0; i < rounds; i++) {

                final var reservation = this.reserveTransferCommand.execute(
                    new ReserveTransferCommand.Input(
                        payer, payee, Currency.USD, AMOUNT, null, null,
                        null));

                final var commit = this.commitTransferCommand.execute(
                    new CommitTransferCommand.Input(reservation.engineOperationId()));

                assertEquals(reservation.engineOperationId(), commit.engineOperationId());
                ids.add(commit.engineOperationId());
            }

            return new Transfers(payer, payee, AMOUNT, ids);
        };
    }

}
