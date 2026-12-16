package org.mojave.core.wallet.engine.tigerbeetle;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mojave.core.wallet.contract.command.position.CutoffId;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InvalidReservationException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.engine.tigerbeetle.TigerBeetleWalletOperationEngine.WalletDbSettings;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.Ledger;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import org.mojave.core.wallet.engine.tigerbeetle.ledger.functions.LiquidityFunction.LiquidityReceipt;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@EnabledIfSystemProperty(named = "tigerbeetle.emptyReplica", matches = ".+")
class TigerBeetleWalletModelTest {

    private static final BigDecimal AMOUNT = new BigDecimal("7.4321");
    private static final BigDecimal ZERO = new BigDecimal("0.0000");

    private static WalletDbSettings settings(final int ledger) {

        return new WalletDbSettings(BigInteger.ZERO, List.of(System.getProperty("tigerbeetle.emptyReplica")), ledger);
    }

    @Test
    void walletReferencesSeeNewPostingsAndRetainHistoricalBoundaries() throws Exception {

        final var settings = settings(940);

        try (final var client = settings.openClient()) {

            final var ledger = new Ledger(client, settings.ledger());
            ledger.hub().initialize();

            final var sender = ledger.wallet(new WalletId(100));
            final var receiver = ledger.wallet(new WalletId(101));
            final var observer = ledger.wallet(sender.id());

            assertThrows(WalletIdNotFoundException.class, observer::balance);

            sender.create(null, null, null);
            receiver.create(null, null, null);
            sender.deposit(AMOUNT, null, null, null);
            sender.allocate(AMOUNT, null, null, null);

            final var reservation = sender.reserve(receiver, AMOUNT, null, null, null);
            final var id = reservation.reservationId();
            final var cutoff = new CutoffId(1);
            final var held = ledger.cutoff(cutoff);

            assertEquals(AMOUNT, observer.balance().reserved());
            assertEquals(ZERO, observer.balance().availableLiquidity());
            assertEquals(ZERO, receiver.balance().position());

            final var committed = ledger.commit(id);

            final var posted = ledger.cutoff(new CutoffId(2));
            final var receipt = ledger.lookupCommittedTransfer(id);

            assertEquals(committed, receipt);
            assertEquals(sender.id(), receipt.sourceWalletId());
            assertEquals(receiver.id(), receipt.destinationWalletId());
            assertEquals(AMOUNT, receipt.amount());

            assertEquals(ZERO, observer.balance().reserved());
            assertEquals(AMOUNT.negate(), observer.balance().position());
            assertEquals(AMOUNT, receiver.balance().position());
            assertEquals(AMOUNT, receiver.balance().availableLiquidity());

            assertEquals(held, ledger.cutoff(cutoff));
            assertEquals(AMOUNT, observer.snapshot(held.timestamp()).reserved());
            assertEquals(ZERO, observer.positionAt(held.timestamp()));
            assertEquals(AMOUNT.negate(), observer.positionAt(posted.timestamp()));
            assertEquals(AMOUNT, receiver.snapshot(posted.timestamp()).position());
            assertThrows(InvalidReservationException.class, () -> ledger.commit(id));
        }
    }

    @Test
    void liquidityReceiptsUsePostedBalancesAndRecoverAfterLaterTransfers() throws Exception {

        final var wallet = new WalletId(103);
        final var other = new WalletId(104);
        final var settings = settings(943);

        final LiquidityReceipt allocation;
        final LiquidityReceipt release;

        try (final var engine = new TigerBeetleWalletOperationEngine(settings)) {

            engine.account().create(wallet, null, null, null);
            engine.account().create(other, null, null, null);

            final var operations = engine.liquidity();
            final var deposit = operations.deposit(wallet, new BigDecimal("500"), null, null, null);
            allocation = operations.allocateWithReceipt(wallet, new BigDecimal("500"), null, null, null);

            final var hold = operations.reserve(wallet, other, new BigDecimal("100"), null, null, null);
            release = operations.releaseWithReceipt(wallet, new BigDecimal("200"));

            assertEquals(wallet, allocation.walletId());
            assertEquals(new BigDecimal("500.0000"), allocation.amount());
            assertEquals(ZERO, allocation.previousBalance());
            assertEquals(allocation.amount(), allocation.currentBalance());

            assertEquals(wallet, release.walletId());
            assertEquals(new BigDecimal("200.0000"), release.amount());
            assertEquals(allocation.currentBalance(), release.previousBalance());
            assertEquals(new BigDecimal("300.0000"), release.currentBalance());
            assertEquals(new BigDecimal("200.0000"), engine.position().balance(wallet).availableLiquidity());

            operations.commit(hold);

            assertThrows(IllegalArgumentException.class,
                () -> engine.recoverLiquidityReceipt(other, release.operationId()));
            assertThrows(IllegalArgumentException.class,
                () -> engine.recoverLiquidityReceipt(wallet, deposit.walletOperationId()));
            assertThrows(IllegalArgumentException.class,
                () -> engine.recoverCashReceipt(wallet, allocation.operationId()));
        }

        try (final var engine = new TigerBeetleWalletOperationEngine(settings)) {

            assertEquals(allocation, engine.recoverLiquidityReceipt(wallet, allocation.operationId()));
            assertEquals(release, engine.recoverLiquidityReceipt(wallet, release.operationId()));
            assertEquals(new BigDecimal("200.0000"), engine.position().balance(wallet).liquidity());
        }
    }

    @Test
    void concurrentAllocationsReturnEachExactPostingBalance() throws Exception {

        final var wallet = new WalletId(105);

        try (final var engine = new TigerBeetleWalletOperationEngine(settings(944));
             final var workers = Executors.newVirtualThreadPerTaskExecutor()) {

            engine.account().create(wallet, null, null, null);
            engine.liquidity().deposit(wallet, new BigDecimal("16"), null, null, null);

            final var futures = new ArrayList<Future<LiquidityReceipt>>();

            for (var index = 0; index < 16; index++) {
                futures.add(workers.submit(() ->
                    engine.liquidity().allocateWithReceipt(wallet, BigDecimal.ONE, null, null, null)));
            }

            final var receipts = new ArrayList<LiquidityReceipt>();

            for (final var future : futures) {
                receipts.add(future.get());
            }

            receipts.sort(Comparator.comparing(LiquidityReceipt::actionAt));

            var balance = ZERO;

            for (final var receipt : receipts) {

                assertEquals(balance, receipt.previousBalance());
                balance = balance.add(BigDecimal.ONE);
                assertEquals(balance, receipt.currentBalance());
                assertEquals(receipt, engine.recoverLiquidityReceipt(wallet, receipt.operationId()));
            }
        }
    }

    @Test
    void rejectsInvalidReferencesBeforePosting() throws Exception {

        final var settings = settings(941);

        try (final var client = settings.openClient()) {

            final var ledger = new Ledger(client, settings.ledger());
            final var other = new Ledger(client, 942);
            final var wallet = ledger.wallet(new WalletId(102));

            assertThrows(IllegalArgumentException.class,
                () -> wallet.reserve(ledger.wallet(wallet.id()), AMOUNT, null, null, null));
            assertThrows(IllegalArgumentException.class,
                () -> wallet.reserve(other.wallet(new WalletId(103)), AMOUNT, null, null, null));

            assertThrows(IllegalArgumentException.class, () -> wallet.snapshot(0));
            assertThrows(IllegalArgumentException.class, () -> wallet.positionAt(-1));
            assertThrows(InvalidReservationException.class, () -> ledger.commit(null));
        }
    }
}
