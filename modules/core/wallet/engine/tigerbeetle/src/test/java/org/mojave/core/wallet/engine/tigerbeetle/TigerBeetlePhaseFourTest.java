package org.mojave.core.wallet.engine.tigerbeetle;

import com.tigerbeetle.Client;
import com.tigerbeetle.CreateTransferStatus;
import com.tigerbeetle.IdBatch;
import com.tigerbeetle.TransferBatch;
import com.tigerbeetle.TransferFlags;
import com.tigerbeetle.UInt128;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashBalanceLimitExceededException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientCashException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientLiquidityException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.engine.tigerbeetle.TigerBeetleWalletOperationEngine.WalletDbSettings;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.support.UserData;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferCode;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferIds;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "tigerbeetle.emptyReplica", matches = ".+")
class TigerBeetlePhaseFourTest {

    private static final WalletId WALLET = new WalletId(123);
    private static final BigDecimal ONE = new BigDecimal("1.0000");
    private static final BigDecimal UNIT = new BigDecimal("0.0001");
    private static final BigInteger MAX = BigInteger.TEN.pow(34).subtract(BigInteger.ONE);

    @Test
    void movesFundsBetweenCashAndLiquidityOnly() throws Exception {

        final var ledger = 910;
        final var settings = settings(ledger);

        try (final var engine = new TigerBeetleWalletOperationEngine(settings);
             final var client = settings.openClient()) {

            final var operations = engine.liquidity();

            assertThrows(WalletIdNotFoundException.class, () -> operations.allocate(WALLET, ONE, null, null, null));
            assertThrows(WalletIdNotFoundException.class, () -> operations.release(WALLET, ONE));

            engine.account().create(WALLET, null, null, null);

            assertThrows(InsufficientCashException.class, () -> operations.allocate(WALLET, ONE, null, null, null));
            assertThrows(InsufficientLiquidityException.class, () -> operations.release(WALLET, UNIT));
            assertThrows(IllegalArgumentException.class, () -> operations.release(WALLET, BigDecimal.ZERO));
            assertThrows(IllegalArgumentException.class,
                () -> operations.allocate(WALLET, new BigDecimal("0.00001"), null, null, null));

            operations.deposit(WALLET, ONE, null, null, null);

            final var allocation = operations.allocate(WALLET, ONE, "tag", null, "ref");
            final var release = operations.release(WALLET, UNIT);

            final var cash = AccountIds.cash(WALLET, ledger);
            final var liquidity = AccountIds.liquidity(WALLET, ledger);
            final var allocated = client.lookupTransfers(new IdBatch(UInt128.asBytes(allocation.id())));
            final var released = client.lookupTransfers(new IdBatch(UInt128.asBytes(release.id())));

            assertTrue(allocated.next());
            assertEquals(TransferCode.ALLOCATE_LIQUIDITY.code(), allocated.getCode());
            assertArrayEquals(UInt128.asBytes(cash), allocated.getDebitAccountId());
            assertArrayEquals(UInt128.asBytes(liquidity), allocated.getCreditAccountId());
            assertArrayEquals(UserData.fingerprint("tag", null, "ref"), allocated.getUserData128());

            assertTrue(released.next());
            assertEquals(TransferCode.RELEASE_LIQUIDITY.code(), released.getCode());
            assertArrayEquals(UInt128.asBytes(liquidity), released.getDebitAccountId());
            assertArrayEquals(UInt128.asBytes(cash), released.getCreditAccountId());

            assertEquals(BigInteger.ONE, balance(client, cash));
            assertEquals(BigInteger.valueOf(9999), balance(client, liquidity));
            assertEquals(BigInteger.ZERO, balance(client, AccountIds.position(WALLET, ledger)));
            assertEquals(BigInteger.ZERO, balance(client, AccountIds.settledPosition(WALLET, ledger)));
            assertEquals(BigInteger.ZERO, balance(client, AccountIds.hubSettlement(ledger)));
            assertEquals(ONE.unscaledValue().negate(), balance(client, AccountIds.hubCash(ledger)));
        }
    }

    @Test
    void onlyUnreservedLiquidityCanBeReleased() throws Exception {

        final var ledger = 911;
        final var settings = settings(ledger);

        try (final var engine = new TigerBeetleWalletOperationEngine(settings);
             final var client = settings.openClient()) {

            engine.account().create(WALLET, null, null, null);

            final var operations = engine.liquidity();
            operations.deposit(WALLET, ONE, null, null, null);
            operations.allocate(WALLET, ONE, null, null, null);

            final var result = client.createTransfers(hold(ledger, 9999));

            assertTrue(result.next());
            assertEquals(CreateTransferStatus.Created, result.getStatus());
            assertThrows(InsufficientLiquidityException.class, () -> operations.release(WALLET, ONE));

            operations.release(WALLET, UNIT);

            assertThrows(InsufficientLiquidityException.class, () -> operations.release(WALLET, UNIT));
            assertEquals(BigInteger.ONE, balance(client, AccountIds.cash(WALLET, ledger)));
            assertEquals(BigInteger.valueOf(9999), balance(client, AccountIds.liquidity(WALLET, ledger)));
        }
    }

    @Test
    void rejectedReleaseIdDoesNotBlockFutureCashCredits() throws Exception {

        final var ledger = 912;
        final var settings = settings(ledger);

        try (final var engine = new TigerBeetleWalletOperationEngine(settings);
             final var client = settings.openClient()) {

            engine.account().create(WALLET, null, null, null);

            final var cash = AccountIds.cash(WALLET, ledger);
            final var failed = new TransferBatch(1);
            failed.add();
            failed.setId(UInt128.asBytes(TransferIds.cashCredit(cash, BigInteger.ZERO).id()));
            failed.setLedger(ledger);
            failed.setDebitAccountId(UInt128.asBytes(AccountIds.liquidity(WALLET, ledger)));
            failed.setCreditAccountId(UInt128.asBytes(cash));
            failed.setCode(TransferCode.RELEASE_LIQUIDITY.code());
            failed.setAmount(1);

            final var result = client.createTransfers(failed);

            assertTrue(result.next());
            assertEquals(CreateTransferStatus.ExceedsCredits, result.getStatus());

            final var deposit = engine.liquidity().deposit(WALLET, ONE, null, null, null);

            assertEquals(TransferIds.cashCredit(cash, BigInteger.ZERO, 1), deposit.walletOperationId());
            assertEquals(ONE, deposit.currentBalance());
        }
    }

    @Test
    void depositAndReleaseCompeteForLastCashUnit() throws Exception {

        final var ledger = 913;
        final var settings = settings(ledger);

        try (final var first = new TigerBeetleWalletOperationEngine(settings);
             final var second = new TigerBeetleWalletOperationEngine(settings);
             final var client = settings.openClient();
             final var executor = Executors.newVirtualThreadPerTaskExecutor()) {

            first.account().create(WALLET, null, null, null);
            first.liquidity().deposit(WALLET, new BigDecimal(MAX, 4), null, null, null);
            first.liquidity().allocate(WALLET, ONE, null, null, null);
            first.liquidity().deposit(WALLET, ONE.subtract(UNIT), null, null, null);

            final var start = new CountDownLatch(1);
            final var deposit = executor.submit(() -> {

                start.await();

                try {
                    first.liquidity().deposit(WALLET, UNIT, null, null, null);
                    return true;
                } catch (final CashBalanceLimitExceededException exception) {
                    return false;
                }
            });
            final var release = executor.submit(() -> {

                start.await();

                try {
                    second.liquidity().release(WALLET, UNIT);
                    return true;
                } catch (final CashBalanceLimitExceededException exception) {
                    return false;
                }
            });

            start.countDown();

            assertTrue(deposit.get() != release.get());
            assertEquals(MAX, balance(client, AccountIds.cash(WALLET, ledger)));
            assertEquals(release.get() ? BigInteger.valueOf(9999) : ONE.unscaledValue(),
                balance(client, AccountIds.liquidity(WALLET, ledger)));

            assertThrows(CashBalanceLimitExceededException.class,
                () -> first.liquidity().release(WALLET, UNIT));
        }
    }

    @Test
    void concurrentHoldAndReleaseCannotSpendTheSameLiquidity() throws Exception {

        final var ledger = 914;
        final var settings = settings(ledger);

        try (final var engine = new TigerBeetleWalletOperationEngine(settings);
             final var client = settings.openClient();
             final var executor = Executors.newVirtualThreadPerTaskExecutor()) {

            engine.account().create(WALLET, null, null, null);
            engine.liquidity().deposit(WALLET, UNIT, null, null, null);
            engine.liquidity().allocate(WALLET, UNIT, null, null, null);

            final var pending = hold(ledger, 1);
            final var start = new CountDownLatch(1);
            final var reservation = executor.submit(() -> {

                start.await();

                final var result = client.createTransfers(pending);

                assertTrue(result.next());

                return result.getStatus();
            });

            final var release = executor.submit(() -> {

                start.await();

                try {
                    engine.liquidity().release(WALLET, UNIT);
                    return true;
                } catch (final InsufficientLiquidityException exception) {
                    return false;
                }
            });

            start.countDown();

            final var released = release.get();

            assertEquals(released ? CreateTransferStatus.ExceedsCredits : CreateTransferStatus.Created,
                reservation.get());
            assertEquals(released ? BigInteger.ONE : BigInteger.ZERO, balance(client, AccountIds.cash(WALLET, ledger)));

            final var liquidity = client.lookupAccounts(new IdBatch(UInt128.asBytes(AccountIds.liquidity(WALLET, ledger))));

            assertTrue(liquidity.next());
            assertEquals(BigInteger.ONE, liquidity.getDebitsPosted().add(liquidity.getDebitsPending()));
        }
    }

    private static TransferBatch hold(final int ledger, final long units) {

        final var pending = new TransferBatch(1);
        pending.add();
        pending.setId(UInt128.id());
        pending.setLedger(ledger);
        pending.setDebitAccountId(UInt128.asBytes(AccountIds.liquidity(WALLET, ledger)));
        pending.setCreditAccountId(UInt128.asBytes(AccountIds.position(WALLET, ledger)));
        pending.setCode(TransferCode.PAYMENT_SEND.code());
        pending.setAmount(units);
        pending.setFlags(TransferFlags.PENDING);

        return pending;
    }

    private static BigInteger balance(final Client client, final BigInteger id) throws InterruptedException {

        final var accounts = client.lookupAccounts(new IdBatch(UInt128.asBytes(id)));

        assertTrue(accounts.next());

        return accounts.getCreditsPosted().subtract(accounts.getDebitsPosted());
    }

    private static WalletDbSettings settings(final int ledger) {

        return new WalletDbSettings(BigInteger.ZERO,
            List.of(System.getProperty("tigerbeetle.emptyReplica")), ledger);
    }
}
