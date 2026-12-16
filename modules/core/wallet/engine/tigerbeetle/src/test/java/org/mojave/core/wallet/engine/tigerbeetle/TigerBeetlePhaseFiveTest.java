package org.mojave.core.wallet.engine.tigerbeetle;

import com.tigerbeetle.Client;
import com.tigerbeetle.CreateTransferStatus;
import com.tigerbeetle.IdBatch;
import com.tigerbeetle.TransferBatch;
import com.tigerbeetle.TransferFlags;
import com.tigerbeetle.UInt128;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientLiquidityException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InvalidReservationException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.LiquidityOperations;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.engine.tigerbeetle.TigerBeetleWalletOperationEngine.WalletDbSettings;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.support.UserData;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.transfer.TransferIds;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.wallet.EngineOperationId;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TigerBeetlePhaseFiveTest {

    private static final WalletId A = new WalletId(10);
    private static final WalletId B = new WalletId(20);
    private static final BigDecimal AMOUNT = new BigDecimal("1.2345");
    private static final BigInteger UNITS = AMOUNT.unscaledValue();
    private static final String REPLICA = "tigerbeetle.emptyReplica";

    @Test
    void roundTripsLegacyAndFullWidthCommandIds() {

        final var mapper = JsonMapper.builder().build();

        for (final var value : List.of(new EngineOperationId(42), new EngineOperationId(TransferIds.newReservation().id()))) {

            final var json = mapper.writeValueAsString(value);

            assertEquals(value, mapper.readValue(json, EngineOperationId.class));
            assertEquals(value, new EngineOperationId.ParamConverter().convert(value.toString()));
        }
    }

    @Test
    @EnabledIfSystemProperty(named = REPLICA, matches = ".+")
    void holdsThenPostsBothWalletsAcrossRestart() throws Exception {

        final var ledger = 915;
        final var settings = settings(ledger);
        final WalletOperationId reservation;

        try (final var engine = funded(settings);
             final var client = settings.openClient()) {

            final var operations = engine.liquidity();
            reservation = operations.reserve(A, B, AMOUNT, "ref", null, "note");

            check(client, AccountIds.liquidity(A, ledger), UNITS, UNITS, BigInteger.ZERO);
            check(client, AccountIds.liquidity(B, ledger), BigInteger.ZERO, BigInteger.ZERO, UNITS);
            check(client, AccountIds.position(A, ledger), BigInteger.ZERO, BigInteger.ZERO, UNITS);
            check(client, AccountIds.position(B, ledger), BigInteger.ZERO, UNITS, BigInteger.ZERO);

            assertThrows(InsufficientLiquidityException.class, () -> operations.release(A, AMOUNT));
            assertThrows(InsufficientLiquidityException.class, () -> operations.release(B, AMOUNT));
            assertThrows(InsufficientLiquidityException.class, () -> operations.reserve(B, A, AMOUNT, null, null, null));
        }

        try (final var engine = new TigerBeetleWalletOperationEngine(settings);
             final var client = settings.openClient()) {

            engine.liquidity().commit(reservation);

            check(client, AccountIds.liquidity(A, ledger), BigInteger.ZERO, BigInteger.ZERO, BigInteger.ZERO);
            check(client, AccountIds.liquidity(B, ledger), UNITS, BigInteger.ZERO, BigInteger.ZERO);
            check(client, AccountIds.position(A, ledger), UNITS.negate(), BigInteger.ZERO, BigInteger.ZERO);
            check(client, AccountIds.position(B, ledger), UNITS, BigInteger.ZERO, BigInteger.ZERO);

            final var posted = client.lookupTransfers(new IdBatch(
                UInt128.asBytes(TransferIds.commitSend(reservation)),
                UInt128.asBytes(TransferIds.commitReceive(reservation))));

            assertEquals(2, posted.getLength());

            while (posted.next()) {
                assertEquals(UNITS, posted.getAmount());
                assertArrayEquals(UserData.fingerprint("ref", null, "note"), posted.getUserData128());
            }

            assertThrows(InvalidReservationException.class, () -> engine.liquidity().commit(reservation));

            engine.liquidity().commit(engine.liquidity().reserve(B, A, AMOUNT, null, null, null));

            check(client, AccountIds.position(A, ledger), BigInteger.ZERO, BigInteger.ZERO, BigInteger.ZERO);
            check(client, AccountIds.position(B, ledger), BigInteger.ZERO, BigInteger.ZERO, BigInteger.ZERO);
        }
    }

    @Test
    @EnabledIfSystemProperty(named = REPLICA, matches = ".+")
    void rejectsInvalidRequestsAndRollsBackMissingDestination() throws Exception {

        final var settings = settings(916);

        try (final var engine = funded(settings);
             final var other = new TigerBeetleWalletOperationEngine(settings(917))) {

            final var operations = engine.liquidity();
            final var missing = new WalletId(99);

            assertThrows(IllegalArgumentException.class, () -> operations.reserve(A, A, AMOUNT, null, null, null));
            assertThrows(IllegalArgumentException.class, () -> operations.reserve(A, B, BigDecimal.ZERO, null, null, null));
            assertThrows(WalletIdNotFoundException.class, () -> operations.reserve(A, missing, AMOUNT, null, null, null));
            assertThrows(WalletIdNotFoundException.class, () -> operations.reserve(missing, B, AMOUNT, null, null, null));
            assertThrows(InvalidReservationException.class, () -> operations.commit(TransferIds.newOperation()));
            assertThrows(InvalidReservationException.class, () -> operations.commit(TransferIds.newReservation()));
            assertThrows(InvalidReservationException.class, () -> operations.commit(null));

            final var valid = operations.reserve(A, B, AMOUNT, null, null, null);

            assertThrows(InvalidReservationException.class, () -> other.liquidity().commit(valid));

            operations.commit(valid);
        }
    }

    @Test
    @EnabledIfSystemProperty(named = REPLICA, matches = ".+")
    void failedReceiveCommitLeavesSendPending() throws Exception {

        final var settings = settings(918);

        try (final var engine = funded(settings);
             final var client = settings.openClient()) {

            final var reservation = engine.liquidity().reserve(A, B, AMOUNT, null, null, null);

            final var cancel = new TransferBatch(1);
            cancel.add();
            cancel.setId(UInt128.id());
            cancel.setPendingId(UInt128.asBytes(TransferIds.pendingReceive(reservation)));
            cancel.setFlags(TransferFlags.VOID_PENDING_TRANSFER);

            final var result = client.createTransfers(cancel);

            assertTrue(result.next());
            assertEquals(CreateTransferStatus.Created, result.getStatus());
            assertThrows(InvalidReservationException.class, () -> engine.liquidity().commit(reservation));

            check(client, AccountIds.liquidity(A, settings.ledger()), UNITS, UNITS, BigInteger.ZERO);
            check(client, AccountIds.position(A, settings.ledger()), BigInteger.ZERO, BigInteger.ZERO, UNITS);
        }
    }

    @Test
    @EnabledIfSystemProperty(named = REPLICA, matches = ".+")
    void concurrentReservationsAndCommitsHaveOneWinner() throws Exception {

        final var settings = settings(919);

        try (final var engine = funded(settings);
             final var other = new TigerBeetleWalletOperationEngine(settings);
             final var client = settings.openClient();
             final var executor = Executors.newVirtualThreadPerTaskExecutor()) {

            final var start = new CountDownLatch(1);
            final var first = executor.submit(reserve(engine.liquidity(), start));
            final var second = executor.submit(reserve(other.liquidity(), start));

            start.countDown();

            assertTrue((first.get() == null) != (second.get() == null));

            final var reservation = first.get() == null ? second.get() : first.get();
            final var commit = new CountDownLatch(1);
            final var left = executor.submit(commit(engine.liquidity(), reservation, commit));
            final var right = executor.submit(commit(other.liquidity(), reservation, commit));

            commit.countDown();

            assertTrue(left.get() != right.get());
            check(client, AccountIds.liquidity(B, settings.ledger()), UNITS, BigInteger.ZERO, BigInteger.ZERO);
        }
    }

    private static Callable<WalletOperationId> reserve(final LiquidityOperations operations, final CountDownLatch start) {

        return () -> {

            start.await();

            try {
                return operations.reserve(A, B, AMOUNT, null, null, null);
            } catch (final InsufficientLiquidityException exception) {
                return null;
            }
        };
    }

    private static Callable<Boolean> commit(final LiquidityOperations operations, final WalletOperationId reservation,
                                            final CountDownLatch start) {

        return () -> {

            start.await();

            try {
                operations.commit(reservation);
                return true;
            } catch (final InvalidReservationException exception) {
                return false;
            }
        };
    }

    private static void check(final Client client, final BigInteger id, final BigInteger posted,
                              final BigInteger pendingDebits, final BigInteger pendingCredits) throws InterruptedException {

        final var accounts = client.lookupAccounts(new IdBatch(UInt128.asBytes(id)));

        assertTrue(accounts.next());

        final var balance = accounts.getCreditsPosted().subtract(accounts.getDebitsPosted());

        assertEquals(posted, accounts.getCode() == 2003 ? balance.negate() : balance);
        assertEquals(pendingDebits, accounts.getDebitsPending());
        assertEquals(pendingCredits, accounts.getCreditsPending());
    }

    private static TigerBeetleWalletOperationEngine funded(final WalletDbSettings settings) throws Exception {

        final var engine = new TigerBeetleWalletOperationEngine(settings);

        try {

            engine.account().create(A, null, null, null);
            engine.account().create(B, null, null, null);

            engine.liquidity().deposit(A, AMOUNT, null, null, null);
            engine.liquidity().allocate(A, AMOUNT, null, null, null);

            return engine;
        } catch (final Exception exception) {
            engine.close();
            throw exception;
        }
    }

    private static WalletDbSettings settings(final int ledger) {

        return new WalletDbSettings(BigInteger.ZERO, List.of(System.getProperty(REPLICA)), ledger);
    }
}
