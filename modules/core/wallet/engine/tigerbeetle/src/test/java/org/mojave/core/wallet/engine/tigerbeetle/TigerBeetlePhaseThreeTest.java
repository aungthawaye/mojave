package org.mojave.core.wallet.engine.tigerbeetle;

import com.tigerbeetle.IdBatch;
import com.tigerbeetle.UInt128;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashBalanceLimitExceededException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientCashException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.engine.tigerbeetle.TigerBeetleWalletOperationEngine.WalletDbSettings;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.support.UserData;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.transfer.TransferCode;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "tigerbeetle.emptyReplica", matches = ".+")
class TigerBeetlePhaseThreeTest {

    private static final WalletId WALLET = new WalletId(123);
    private static final BigDecimal ONE = new BigDecimal("1.0000");
    private static final BigDecimal ZERO = new BigDecimal("0.0000");
    private static final BigDecimal UNIT = new BigDecimal("0.0001");
    private static final BigDecimal MAXIMUM = new BigDecimal("999999999999999999999999999999.9999");

    @Test
    void recordsCashJournalAndReceipts() throws Exception {

        final var ledger = 906;
        final var settings = settings(ledger);

        try (final var engine = new TigerBeetleWalletOperationEngine(settings);
             final var client = settings.openClient()) {

            engine.account().create(WALLET, null, null, null);

            final var deposit = engine.liquidity().deposit(WALLET, ONE, "reference", "ငွေ", null);
            final var withdrawal = engine.liquidity().withdraw(WALLET, UNIT, null, "", "out");

            assertEquals(ZERO, deposit.previousBalance());
            assertEquals(ONE, deposit.currentBalance());
            assertEquals(ONE, withdrawal.previousBalance());
            assertEquals(ONE.subtract(UNIT), withdrawal.currentBalance());
            assertTrue(deposit.actionAt().isBefore(withdrawal.actionAt()));

            assertEquals(deposit, engine.recoverCashReceipt(WALLET, deposit.walletOperationId()));
            assertEquals(withdrawal, engine.recoverCashReceipt(WALLET, withdrawal.walletOperationId()));
            assertThrows(IllegalArgumentException.class,
                () -> engine.recoverCashReceipt(new WalletId(124), deposit.walletOperationId()));

            final var hub = UInt128.asBytes(AccountIds.hubCash(ledger));
            final var cash = UInt128.asBytes(AccountIds.cash(WALLET, ledger));

            for (final var receipt : List.of(deposit, withdrawal)) {

                final var incoming = receipt == deposit;
                final var id = UInt128.asBytes(receipt.walletOperationId().id());
                final var transfers = client.lookupTransfers(new IdBatch(id));

                assertTrue(transfers.next());
                assertEquals(Instant.ofEpochSecond(0, transfers.getTimestamp()), receipt.actionAt());
                assertEquals(ledger, transfers.getLedger());
                assertEquals(incoming ? TransferCode.DEPOSIT_CASH.code() : TransferCode.WITHDRAW_CASH.code(),
                    transfers.getCode());
                assertArrayEquals(incoming ? hub : cash, transfers.getDebitAccountId());
                assertArrayEquals(incoming ? cash : hub, transfers.getCreditAccountId());
                assertArrayEquals(incoming ? UserData.fingerprint("reference", "ငွေ", null) :
                    UserData.fingerprint(null, "", "out"), transfers.getUserData128());
            }

            final var accounts = client.lookupAccounts(new IdBatch(hub));

            assertTrue(accounts.next());
            assertEquals(ONE.unscaledValue(), accounts.getDebitsPosted());
            assertEquals(UNIT.unscaledValue(), accounts.getCreditsPosted());
        }
    }

    @Test
    void rejectsMissingWalletAndInvalidAmounts() throws Exception {

        try (final var engine = new TigerBeetleWalletOperationEngine(settings(907))) {

            final var cash = engine.liquidity();

            assertThrows(WalletIdNotFoundException.class, () -> cash.deposit(WALLET, ONE, null, null, null));
            assertThrows(WalletIdNotFoundException.class, () -> cash.withdraw(WALLET, ONE, null, null, null));

            engine.account().create(WALLET, null, null, null);

            assertThrows(IllegalArgumentException.class, () -> cash.deposit(WALLET, ZERO, null, null, null));
            assertThrows(IllegalArgumentException.class,
                () -> cash.withdraw(WALLET, new BigDecimal("0.00001"), null, null, null));
            assertThrows(InsufficientCashException.class, () -> cash.withdraw(WALLET, UNIT, null, null, null));

            assertEquals(ZERO, cash.deposit(WALLET, ONE, null, null, null).previousBalance());
        }
    }

    @Test
    void competingDepositsAndWithdrawalsHaveExactHistoricalReceipts() throws Exception {

        try (final var engine = new TigerBeetleWalletOperationEngine(settings(908))) {

            engine.account().create(WALLET, null, null, null);

            final var cash = engine.liquidity();
            final var deposits = race(12, () -> cash.deposit(WALLET, ONE, null, null, null));
            final var withdrawals = race(16, () -> {

                try {
                    return cash.withdraw(WALLET, ONE, null, null, null);
                } catch (final InsufficientCashException exception) {
                    return null;
                }
            });

            assertEquals(12, deposits.size());
            assertEquals(12, withdrawals.size());

            final var ids = new HashSet<BigInteger>();
            var balance = ZERO;

            for (final var receipt : deposits) {

                assertTrue(ids.add(receipt.walletOperationId().id()));
                assertEquals(balance, receipt.previousBalance());

                balance = balance.add(ONE);

                assertEquals(balance, receipt.currentBalance());
            }

            for (final var receipt : withdrawals) {

                assertTrue(ids.add(receipt.walletOperationId().id()));
                assertEquals(balance, receipt.previousBalance());

                balance = balance.subtract(ONE);

                assertEquals(balance, receipt.currentBalance());
            }

            assertEquals(ZERO, balance);
        }
    }

    @Test
    void enforcesCashCeilingAcrossClientsAndReusesWithdrawnHeadroom() throws Exception {

        final var settings = settings(909);

        try (final var first = new TigerBeetleWalletOperationEngine(settings);
             final var second = new TigerBeetleWalletOperationEngine(settings)) {

            first.account().create(WALLET, null, null, null);
            first.liquidity().deposit(WALLET, MAXIMUM.subtract(UNIT), null, null, null);

            final var clients = List.of(first, second);
            final var attempts = new AtomicInteger();
            final var accepted = race(8, () -> {

                final var index = attempts.getAndIncrement();

                try {
                    return clients.get(index % 2).liquidity().deposit(WALLET, UNIT, "request-" + index, null, null);
                } catch (final CashBalanceLimitExceededException exception) {
                    return null;
                }
            });

            assertEquals(1, accepted.size());
            assertEquals(MAXIMUM, accepted.getFirst().currentBalance());

            second.liquidity().withdraw(WALLET, ONE, null, null, null);

            assertEquals(MAXIMUM, first.liquidity().deposit(WALLET, ONE, null, null, null).currentBalance());
        }
    }

    private static List<CashReceipt> race(final int count, final Callable<CashReceipt> action) throws Exception {

        final var start = new CountDownLatch(1);
        final var tasks = new ArrayList<Future<CashReceipt>>();
        final var receipts = new ArrayList<CashReceipt>();

        try (final var executor = Executors.newVirtualThreadPerTaskExecutor()) {

            for (var index = 0; index < count; index++) {
                tasks.add(executor.submit(() -> {
                    start.await();
                    return action.call();
                }));
            }

            start.countDown();

            for (final var task : tasks) {

                final var receipt = task.get();

                if (receipt != null) {
                    receipts.add(receipt);
                }
            }
        }

        receipts.sort(Comparator.comparing(CashReceipt::actionAt));

        return receipts;
    }

    private static WalletDbSettings settings(final int ledger) {

        return new WalletDbSettings(BigInteger.ZERO,
            List.of(System.getProperty("tigerbeetle.emptyReplica")), ledger);
    }
}
