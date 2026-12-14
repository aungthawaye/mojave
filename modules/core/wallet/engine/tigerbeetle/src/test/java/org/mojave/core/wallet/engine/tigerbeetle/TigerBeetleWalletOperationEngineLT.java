package org.mojave.core.wallet.engine.tigerbeetle;

import org.junit.jupiter.api.Test;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.engine.tigerbeetle.TigerBeetleWalletOperationEngine.WalletDbSettings;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class TigerBeetleWalletOperationEngineLT {

    private static final Logger LOGGER = LoggerFactory.getLogger(TigerBeetleWalletOperationEngineLT.class);
    private static final BigDecimal AMOUNT = new BigDecimal("10.1234");
    private static final List<WalletId> WALLETS = List.of(new WalletId(1), new WalletId(2), new WalletId(3));

    @Test
    void circularTransfers() throws Exception {

        final var address = System.getProperty("tigerbeetle.emptyReplica", "");
        final var rounds = Integer.getInteger("wallet.load.rounds", 1000);
        final var parallel = Integer.getInteger("wallet.load.parallel", 1);
        final var warmup = Integer.getInteger("wallet.load.warmup", 100);

        assertTrue(address.matches("127[.]0[.]0[.]1:[0-9]+"), "Use run_wallet_load.py with a disposable replica");
        assertTrue(rounds > 0 && parallel > 0 && warmup >= 0);

        final var workers = Math.multiplyExact(parallel, WALLETS.size());
        final var total = Integer.getInteger("wallet.load.total", Math.multiplyExact(rounds, workers));
        final var warmupCount = Math.multiplyExact(warmup, workers);

        assertTrue(total >= workers);

        final var maxOutgoing = Math.ceilDiv(Math.max(total, warmupCount), WALLETS.size());
        final var budget = AMOUNT.multiply(BigDecimal.valueOf(maxOutgoing));
        final var settings = new WalletDbSettings(BigInteger.ZERO, List.of(address), 925);

        try (final var engine = new TigerBeetleWalletOperationEngine(settings)) {

            for (final var wallet : WALLETS) {

                engine.account().create(wallet, null, null, null);
                engine.liquidity().deposit(wallet, budget, null, null, null);
                engine.liquidity().allocate(wallet, budget, null, null, null);
            }

            if (warmup > 0) {
                run(engine.liquidity(), warmupCount, workers);
            }

            verify(engine, budget, 0);

            final var result = run(engine.liquidity(), total, workers);

            verify(engine, budget, total);
            result.report();
        }
    }

    private static Result run(final WalletOperationEngine.LiquidityOperations operations,
                              final int total, final int workers) throws Exception {

        final var completed = new AtomicInteger();
        final var latency = new long[total];
        final var ready = new CountDownLatch(workers);
        final var start = new CountDownLatch(1);
        final var futures = new ArrayList<Future<Void>>();

        try (final var executor = Executors.newVirtualThreadPerTaskExecutor()) {

            for (var worker = 0; worker < workers; worker++) {

                final var source = WALLETS.get(worker % WALLETS.size());
                final var destination = WALLETS.get((worker + 1) % WALLETS.size());
                final var rounds = total / workers + (worker < total % workers ? 1 : 0);
                final var offset = worker * (total / workers) + Math.min(worker, total % workers);

                futures.add(executor.submit(() -> {

                    ready.countDown();
                    start.await();

                    for (var round = 0; round < rounds; round++) {

                        final var before = System.nanoTime();
                        final var id = operations.reserve(source, destination, AMOUNT, null, null, null);
                        operations.commit(id);
                        latency[offset + round] = System.nanoTime() - before;

                        final var count = completed.incrementAndGet();

                        if (count % 10000 == 0) {
                            LOGGER.info("Completed {} of {} transfers", count, total);
                        }
                    }

                    return null;
                }));
            }

            try {
                ready.await();
            } catch (final InterruptedException exception) {
                start.countDown();
                throw exception;
            }

            final var before = System.nanoTime();
            start.countDown();

            for (final var future : futures) {
                future.get();
            }

            final var elapsed = System.nanoTime() - before;

            assertEquals(total, completed.get());

            return new Result(workers, elapsed, latency);
        }
    }

    private static void verify(final WalletOperationEngine engine, final BigDecimal budget,
                               final int total) throws Exception {

        final var remainder = total % WALLETS.size();

        for (var index = 0; index < WALLETS.size(); index++) {

            // Extra transfers form a chain from the first wallet to the wallet at the remainder index.
            final var wallet = WALLETS.get(index);
            final var change = AMOUNT.multiply(BigDecimal.valueOf((index == remainder ? 1 : 0) -
                (index == 0 ? 1 : 0)));

            final var balance = engine.position().balance(wallet);

            assertEquals(0, budget.add(change).compareTo(balance.liquidity()));
            assertEquals(0, balance.cash().signum());
            assertEquals(0, balance.reserved().signum());
            assertEquals(0, change.compareTo(balance.position()));
            assertEquals(0, balance.settledPosition().signum());
        }
    }

    private record Result(int workers, long elapsed, long[] latency) {

        private void report() {

            Arrays.sort(this.latency);

            final var seconds = this.elapsed / 1_000_000_000.0;

            LOGGER.info(String.format(Locale.ROOT,
                "TigerBeetle load: %d workers, %d transfers in %.3f s, %.1f transfers/sec, " +
                    "p50 %.3f ms, p95 %.3f ms, p99 %.3f ms, max %.3f ms",
                this.workers, this.latency.length, seconds, this.latency.length / seconds,
                this.percentile(50), this.percentile(95), this.percentile(99), this.percentile(100)));
        }

        private double percentile(final int percent) {

            final var index = (int) Math.ceil(this.latency.length * (percent / 100.0)) - 1;

            return this.latency[index] / 1_000_000.0;
        }
    }
}
