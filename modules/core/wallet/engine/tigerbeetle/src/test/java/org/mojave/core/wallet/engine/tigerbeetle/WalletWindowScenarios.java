package org.mojave.core.wallet.engine.tigerbeetle;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoff;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoffNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class WalletWindowScenarios {

    private static final BigDecimal ZERO = new BigDecimal("0.0000");
    private static final BigDecimal ONE = new BigDecimal("1.0000");

    private WalletWindowScenarios() { }

    static void historicalBalances(final WalletOperationEngine engine) throws Exception {

        final var a = new WalletId(101);
        final var b = new WalletId(102);
        final var opening = new SettlementWindowId(100);
        final var first = new SettlementWindowId(101);
        final var second = new SettlementWindowId(102);
        final var third = new SettlementWindowId(103);
        final var positions = engine.position();
        final var settlements = engine.settlement();
        final var operations = engine.liquidity();

        assertThrows(SettlementCutoffNotFoundException.class, () -> settlements.lookupCutoff(opening));
        assertThrows(WalletIdNotFoundException.class, () -> positions.balance(a));

        final var initial = settlements.cutoff(opening);

        assertThrows(WalletIdNotFoundException.class, () -> positions.snapshot(a, initial.timestamp()));

        engine.account().create(a, null, null, null);
        engine.account().create(b, null, null, null);

        assertEquals(ZERO, positions.balance(a).openPosition());
        assertThrows(IllegalArgumentException.class, () -> positions.snapshot(a, 0));

        operations.deposit(a, new BigDecimal("3.5000"), null, null, null);
        operations.allocate(a, new BigDecimal("2.5000"), null, null, null);

        final var hold = operations.reserve(a, b, ONE, null, null, null);
        final var reserved = settlements.cutoff(first);

        operations.commit(hold);

        final var committed = settlements.cutoff(second);

        operations.commit(operations.reserve(b, a, new BigDecimal("0.2500"), null, null, null));

        final var closing = settlements.cutoff(third);

        operations.release(b, new BigDecimal("0.7500"));
        operations.withdraw(b, new BigDecimal("0.5000"), null, null, null);

        final var before = positions.snapshot(a, initial.timestamp());
        final var pending = positions.snapshot(a, reserved.timestamp());
        final var paid = positions.snapshot(a, committed.timestamp());
        final var receiver = positions.snapshot(b, closing.timestamp());

        assertEquals(ZERO, before.cash());
        assertEquals(ZERO, before.liquidity());
        assertEquals(ONE, pending.cash());
        assertEquals(ONE, pending.reserved());
        assertEquals(new BigDecimal("1.5000"), pending.availableLiquidity());
        assertEquals(ZERO, pending.position());
        assertEquals(ZERO, positions.snapshot(b, reserved.timestamp()).availableLiquidity());
        assertEquals(ZERO, paid.reserved());
        assertEquals(ONE.negate(), paid.position());
        assertEquals(ONE, paid.payable());
        assertEquals(ZERO, paid.receivable());
        assertEquals(ZERO, paid.settledPosition());
        assertEquals(committed.timestamp(), paid.timestamp());

        assertEquals(new BigDecimal("0.7500"), receiver.receivable());
        assertEquals(new BigDecimal("0.7500"), receiver.liquidity());
        assertEquals(new BigDecimal("0.2500"), positions.balance(b).cash());
        assertEquals(ZERO, positions.balance(b).liquidity());

        assertEquals(ZERO, settlements.calculate(a, opening, first).netPosition());
        assertEquals(ONE, settlements.calculate(a, first, second).payable());
        assertEquals(ONE, settlements.calculate(b, first, second).receivable());

        final var latest = settlements.calculate(a, second, third);

        assertEquals(ONE.negate(), latest.openingPosition());
        assertEquals(new BigDecimal("-0.7500"), latest.closingPosition());
        assertEquals(new BigDecimal("0.2500"), latest.receivable());
        assertEquals(ZERO, latest.payable());
        assertEquals(new BigDecimal("0.7500"), positions.balance(a).payable());

        assertThrows(IllegalArgumentException.class, () -> settlements.calculate(a, second, first));
        assertThrows(IllegalArgumentException.class, () -> settlements.calculate(a, first, first));
        assertEquals(reserved, settlements.cutoff(first));
    }

    static void duplicateCutoffs(final WalletOperationEngine engine) throws Exception {

        final var window = new SettlementWindowId(200);
        final var start = new CountDownLatch(1);
        final var requests = new ArrayList<Future<SettlementCutoff>>();

        try (final var executor = Executors.newVirtualThreadPerTaskExecutor()) {

            for (var index = 0; index < 16; index++) {
                requests.add(executor.submit(() -> {
                    start.await();
                    return engine.settlement().cutoff(window);
                }));
            }

            start.countDown();

            final var first = requests.getFirst().get();

            for (final var request : requests) {
                assertEquals(first, request.get());
            }

            assertEquals(first, engine.settlement().lookupCutoff(window));
        }
    }

    static void concurrentPayments(final WalletOperationEngine engine) throws Exception {

        final var wallets = List.of(new WalletId(301), new WalletId(302), new WalletId(303));
        final var settlements = engine.settlement();
        final var markers = new ArrayList<SettlementCutoff>();
        final var barrier = new CyclicBarrier(wallets.size() + 1);
        final var workers = new ArrayList<Future<Void>>();
        final var rounds = 20;

        for (final var wallet : wallets) {

            engine.account().create(wallet, null, null, null);
            engine.liquidity().deposit(wallet, new BigDecimal("200.0000"), null, null, null);
            engine.liquidity().allocate(wallet, new BigDecimal("200.0000"), null, null, null);
        }

        markers.add(settlements.cutoff(new SettlementWindowId(300)));

        try (final var executor = Executors.newVirtualThreadPerTaskExecutor()) {

            for (var index = 0; index < wallets.size(); index++) {

                final var source = wallets.get(index);
                final var destination = wallets.get((index + 1) % wallets.size());
                final var amount = ONE.multiply(BigDecimal.valueOf(index + 1L));

                workers.add(executor.submit(() -> {

                    for (var round = 0; round < rounds; round++) {

                        final var id = engine.liquidity().reserve(source, destination, amount, null, null, null);

                        barrier.await(15, TimeUnit.SECONDS);
                        engine.liquidity().commit(id);
                    }

                    return null;
                }));
            }

            for (var round = 0; round < rounds; round++) {

                barrier.await(15, TimeUnit.SECONDS);
                markers.add(settlements.cutoff(new SettlementWindowId(301 + round)));
            }

            for (final var worker : workers) {
                worker.get();
            }
        }

        markers.add(settlements.cutoff(new SettlementWindowId(400)));

        for (var index = 1; index < markers.size(); index++) {

            final var previous = markers.get(index - 1);
            final var current = markers.get(index);

            assertTrue(previous.timestamp() < current.timestamp());

            var payable = ZERO;
            var receivable = ZERO;
            var total = ZERO;

            for (final var wallet : wallets) {

                final var result = settlements.calculate(wallet,
                    previous.settlementWindowId(), current.settlementWindowId());

                total = total.add(result.closingPosition());
                payable = payable.add(result.payable());
                receivable = receivable.add(result.receivable());
            }

            assertEquals(ZERO, total);
            assertEquals(payable, receivable);
        }

        final var last = markers.getLast().timestamp();

        assertEquals(new BigDecimal("40.0000"), engine.position().snapshot(wallets.getFirst(), last).position());
        assertEquals(new BigDecimal("-20.0000"), engine.position().snapshot(wallets.getLast(), last).position());
    }
}
