package org.mojave.core.wallet.engine.tigerbeetle;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementAmountMismatchException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementConflictException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoffNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementDirection;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementDirectionMismatchException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class WalletSettlementScenarios {

    private static final BigDecimal ZERO = new BigDecimal("0.0000");
    private static final BigDecimal ONE = new BigDecimal("1.0000");
    private static final BigDecimal TWO = new BigDecimal("2.0000");

    private WalletSettlementScenarios() { }

    static void delayedWindows(final WalletOperationEngine engine) throws Exception {

        final var a = new WalletId(801);
        final var b = new WalletId(802);
        final var c = new WalletId(803);
        final var wallets = List.of(a, b, c);
        final var opening = new SettlementWindowId(800);
        final var first = new SettlementWindowId(801);
        final var second = new SettlementWindowId(802);
        final var settlement = engine.settlement();
        final var positions = engine.position();

        settlement.cutoff(opening);
        fund(engine, a);
        engine.account().create(b, null, null, null);
        engine.account().create(c, null, null, null);

        pay(engine, a, b, TWO);
        settlement.cutoff(first);

        // B spends the entire receipt before settlement. A receives one unit back.
        pay(engine, b, a, ONE);
        pay(engine, b, c, ONE);

        final var cutoff = settlement.cutoff(second);

        pay(engine, a, c, ONE);

        assertEquals(ZERO, positions.balance(b).liquidity());
        assertThrows(SettlementConflictException.class, () -> settlement.settleReceivable(a, first, second, ONE));
        assertThrows(SettlementNotFoundException.class, () -> settlement.lookupSettlement(a, first));

        final var before = settlement.reconcile(opening, first, wallets);

        assertFalse(before.reconciled());
        assertEquals(2, before.expectedPostingCount());
        assertEquals(0, before.completedPostingCount());
        assertEquals(ZERO, before.hubSettlementMovement());

        final var live = positions.balance(a);
        final var payable = settlement.settlePayable(a, opening, first, TWO);
        final var partial = settlement.reconcile(opening, first, wallets);

        assertEquals(SettlementDirection.PAYABLE, payable.direction());
        assertEquals(ZERO, payable.previousSettledPosition());
        assertEquals(TWO, payable.currentSettledPosition());
        assertTrue(payable.timestamp() > cutoff.timestamp());
        assertEquals(TWO.negate(), partial.hubSettlementMovement());
        assertEquals(1, partial.completedPostingCount());
        assertFalse(partial.reconciled());

        final var after = positions.balance(a);

        assertEquals(live.cash(), after.cash());
        assertEquals(live.liquidity(), after.liquidity());
        assertEquals(live.position(), after.position());
        assertEquals(live.reserved(), after.reserved());
        assertEquals(TWO, after.settledPosition());
        assertEquals(ZERO, positions.snapshot(a, cutoff.timestamp()).settledPosition());
        assertEquals(TWO, positions.snapshot(a, payable.timestamp()).settledPosition());

        final var receivable = settlement.settleReceivable(b, opening, first, TWO);

        assertEquals(TWO.negate(), receivable.currentSettledPosition());
        assertEquals(ZERO, positions.balance(b).liquidity());
        assertTrue(settlement.reconcile(opening, first, wallets).reconciled());
        assertThrows(SettlementNotFoundException.class, () -> settlement.lookupSettlement(c, first));
        assertThrows(SettlementConflictException.class, () -> settlement.settlePayable(a, opening, second, ONE));

        settlement.settleReceivable(a, first, second, ONE);
        settlement.settlePayable(b, first, second, TWO);
        settlement.settleReceivable(c, first, second, ONE);

        assertEquals(ONE.negate(), positions.balance(a).openPosition());
        assertEquals(ZERO, positions.balance(b).openPosition());
        assertEquals(ONE, positions.balance(c).openPosition());
        assertEquals(payable, settlement.settlePayable(a, opening, first, TWO));
        assertEquals(receivable, settlement.lookupSettlement(b, first));
        assertTrue(settlement.reconcile(opening, first, wallets).reconciled());
        assertTrue(settlement.reconcile(first, second, wallets).reconciled());
    }

    static void validation(final WalletOperationEngine engine) throws Exception {

        final var a = new WalletId(811);
        final var b = new WalletId(812);
        final var opening = new SettlementWindowId(810);
        final var idle = new SettlementWindowId(811);
        final var closing = new SettlementWindowId(812);
        final var settlement = engine.settlement();

        fund(engine, a);
        engine.account().create(b, null, null, null);
        settlement.cutoff(opening);
        settlement.cutoff(idle);

        assertTrue(settlement.reconcile(opening, idle, List.of(a, b)).reconciled());
        assertThrows(SettlementDirectionMismatchException.class,
            () -> settlement.settlePayable(a, opening, idle, ONE));

        pay(engine, a, b, ONE);
        settlement.cutoff(closing);

        assertThrows(WalletIdNotFoundException.class,
            () -> settlement.settlePayable(new WalletId(9876), idle, closing, ONE));
        assertThrows(SettlementCutoffNotFoundException.class,
            () -> settlement.settlePayable(a, idle, new SettlementWindowId(9876), ONE));
        assertThrows(IllegalArgumentException.class, () -> settlement.settlePayable(a, closing, idle, ONE));
        assertThrows(IllegalArgumentException.class, () -> settlement.reconcile(idle, closing, List.of()));
        assertThrows(IllegalArgumentException.class, () -> settlement.reconcile(idle, closing, List.of(a, a)));

        for (final var invalid : List.of(ZERO, ONE.negate(), new BigDecimal("0.00001"))) {
            assertThrows(IllegalArgumentException.class, () -> settlement.settlePayable(a, idle, closing, invalid));
        }

        assertThrows(SettlementAmountMismatchException.class, () -> settlement.settlePayable(a, idle, closing, TWO));
        assertThrows(SettlementDirectionMismatchException.class,
            () -> settlement.settleReceivable(a, idle, closing, ONE));
        assertThrows(SettlementDirectionMismatchException.class, () -> settlement.settlePayable(b, idle, closing, ONE));

        assertEquals(ZERO, engine.position().balance(a).settledPosition());

        settlement.settlePayable(a, idle, closing, ONE);

        assertThrows(SettlementConflictException.class, () -> settlement.settlePayable(a, idle, closing, TWO));
        assertThrows(SettlementConflictException.class, () -> settlement.settleReceivable(a, idle, closing, ONE));
        assertThrows(SettlementConflictException.class, () -> settlement.settlePayable(a, opening, closing, ONE));
        assertThrows(SettlementConflictException.class, () -> settlement.reconcile(opening, closing, List.of(a, b)));

        settlement.settleReceivable(b, idle, closing, ONE);

        assertTrue(settlement.reconcile(idle, closing, List.of(a, b)).reconciled());
    }

    static void missingOffsettingPair(final WalletOperationEngine engine) throws Exception {

        final var a = new WalletId(831);
        final var b = new WalletId(832);
        final var c = new WalletId(833);
        final var d = new WalletId(834);
        final var wallets = List.of(a, b, c, d);
        final var opening = new SettlementWindowId(830);
        final var closing = new SettlementWindowId(831);
        final var settlement = engine.settlement();

        fund(engine, a);
        fund(engine, c);
        engine.account().create(b, null, null, null);
        engine.account().create(d, null, null, null);

        settlement.cutoff(opening);
        pay(engine, a, b, ONE);
        pay(engine, c, d, TWO);
        settlement.cutoff(closing);

        settlement.settlePayable(a, opening, closing, ONE);
        settlement.settleReceivable(b, opening, closing, ONE);

        final var partial = settlement.reconcile(opening, closing, wallets);

        assertEquals(4, partial.expectedPostingCount());
        assertEquals(2, partial.completedPostingCount());
        assertEquals(ZERO, partial.hubSettlementMovement());
        assertEquals(ONE.add(TWO), partial.totalPayable());
        assertEquals(ONE.add(TWO), partial.totalReceivable());
        assertFalse(partial.reconciled());

        settlement.settleReceivable(d, opening, closing, TWO);
        settlement.settlePayable(c, opening, closing, TWO);

        assertTrue(settlement.reconcile(opening, closing, wallets).reconciled());
    }

    static void overlappingRequests(final WalletOperationEngine engine) throws Exception {

        final var a = new WalletId(841);
        final var b = new WalletId(842);
        final var opening = new SettlementWindowId(840);
        final var first = new SettlementWindowId(841);
        final var second = new SettlementWindowId(842);
        final var settlement = engine.settlement();

        fund(engine, a);
        engine.account().create(b, null, null, null);
        settlement.cutoff(opening);
        pay(engine, a, b, ONE);
        settlement.cutoff(first);
        settlement.cutoff(second);

        final var start = new CountDownLatch(1);
        final var requests = new ArrayList<Future<SettlementWindowId>>();

        try (final var executor = Executors.newVirtualThreadPerTaskExecutor()) {

            for (final var closing : List.of(first, second)) {
                requests.add(executor.submit(() -> {

                    start.await();

                    try {
                        return settlement.settlePayable(a, opening, closing, ONE).currentWindowId();
                    } catch (final SettlementConflictException exception) {
                        return null;
                    }
                }));
            }

            start.countDown();

            final var left = requests.getFirst().get();
            final var right = requests.getLast().get();

            assertTrue((left == null) != (right == null));
            assertEquals(ONE, engine.position().balance(a).settledPosition());

            final var winner = left == null ? right : left;

            settlement.settleReceivable(b, opening, winner, ONE);

            assertTrue(settlement.reconcile(opening, winner, List.of(a, b)).reconciled());
        }
    }

    static SettlementReceipt concurrentRetries(final WalletOperationEngine first,
                                                final WalletOperationEngine second) throws Exception {

        final var a = new WalletId(821);
        final var b = new WalletId(822);
        final var opening = new SettlementWindowId(820);
        final var closing = new SettlementWindowId(821);
        final var settlement = first.settlement();

        fund(first, a);
        first.account().create(b, null, null, null);
        settlement.cutoff(opening);
        pay(first, a, b, ONE);
        settlement.cutoff(closing);

        final var start = new CountDownLatch(1);
        final var requests = new ArrayList<Future<SettlementReceipt>>();

        try (final var executor = Executors.newVirtualThreadPerTaskExecutor()) {

            for (var i = 0; i < 16; i++) {

                final var operations = i % 2 == 0 ? first.settlement() : second.settlement();

                requests.add(executor.submit(() -> {
                    start.await();
                    return operations.settlePayable(a, opening, closing, ONE);
                }));
            }

            final var receive = executor.submit(() -> {
                start.await();
                return settlement.settleReceivable(b, opening, closing, ONE);
            });
            final var release = executor.submit(() -> {
                start.await();
                return first.liquidity().release(b, ONE);
            });
            final var payment = executor.submit(() -> {
                start.await();
                pay(second, a, b, ONE);
                return true;
            });

            start.countDown();

            final var winner = requests.getFirst().get();

            for (final var request : requests) {
                assertEquals(winner, request.get());
            }

            assertEquals(ONE.negate(), receive.get().currentSettledPosition());
            release.get();
            assertTrue(payment.get());

            assertEquals(ONE, first.position().balance(a).settledPosition());
            assertEquals(ONE.negate(), first.position().balance(a).openPosition());
            assertEquals(ONE, first.position().balance(b).cash());
            assertEquals(ONE, first.position().balance(b).liquidity());
            assertTrue(settlement.reconcile(opening, closing, List.of(a, b)).reconciled());

            return winner;
        }
    }

    private static void fund(final WalletOperationEngine engine, final WalletId wallet) throws Exception {

        final var amount = new BigDecimal("10.0000");

        engine.account().create(wallet, null, null, null);
        engine.liquidity().deposit(wallet, amount, null, null, null);
        engine.liquidity().allocate(wallet, amount, null, null, null);
    }

    private static void pay(final WalletOperationEngine engine, final WalletId source,
                            final WalletId destination, final BigDecimal amount) throws Exception {

        final var id = engine.liquidity().reserve(source, destination, amount, null, null, null);

        engine.liquidity().commit(id);
    }
}
