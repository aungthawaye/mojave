package org.mojave.core.wallet.engine.tigerbeetle;

import com.tigerbeetle.AccountBatch;
import com.tigerbeetle.AccountFlags;
import com.tigerbeetle.Client;
import com.tigerbeetle.CreateAccountStatus;
import com.tigerbeetle.IdBatch;
import com.tigerbeetle.UInt128;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.DuplicateWalletIdException;
import org.mojave.core.wallet.engine.tigerbeetle.TigerBeetleWalletOperationEngine.WalletDbSettings;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountCode;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountIds;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigInteger;
import java.util.List;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "tigerbeetle.emptyReplica", matches = ".+")
class TigerBeetlePhaseTwoTest {

    private static final WalletId WALLET = new WalletId(42);

    @Test
    void concurrentStartupAndCreationProduceOneWallet() throws Exception {

        final var settings = settings(902);

        try (final var executor = Executors.newVirtualThreadPerTaskExecutor()) {

            final var first = executor.submit(() -> create(settings));
            final var second = executor.submit(() -> create(settings));

            assertTrue((first.get() == 0) != (second.get() == 0));

            try (final var client = settings.openClient()) {

                final var ledger = settings.ledger();

                check(client, ledger, AccountIds.hubCash(ledger), AccountCode.HUB_CASH);
                check(client, ledger, AccountIds.hubSettlement(ledger), AccountCode.HUB_SETTLEMENT);

                final var cash = check(client, ledger, AccountIds.cash(WALLET, ledger), AccountCode.CASH);
                final var liquidity = check(client, ledger, AccountIds.liquidity(WALLET, ledger), AccountCode.LIQUIDITY);
                final var position = check(client, ledger, AccountIds.position(WALLET, ledger), AccountCode.POSITION);
                final var settled = check(client, ledger,
                    AccountIds.settledPosition(WALLET, ledger), AccountCode.SETTLED_POSITION);

                assertEquals(first.get() + second.get(), settled.getTimestamp());
                assertTrue(cash.getTimestamp() < liquidity.getTimestamp());
                assertTrue(liquidity.getTimestamp() < position.getTimestamp());
                assertTrue(position.getTimestamp() < settled.getTimestamp());

                assertArrayEquals(cash.getUserData128(), settled.getUserData128());
                assertTrue(UInt128.asBigInteger(cash.getUserData128()).signum() > 0);
            }
        }

        try (final var engine = new TigerBeetleWalletOperationEngine(settings)) {

            assertThrows(DuplicateWalletIdException.class,
                () -> engine.account().create(WALLET, "another tag", null, null));
            assertThrows(UnsupportedOperationException.class, () -> engine.account().terminate(WALLET));
        }
    }

    @Test
    void provisionsOnlyMissingHubAccount() throws Exception {

        final var settings = settings(903);
        final var ledger = settings.ledger();

        try (final var client = settings.openClient()) {

            final var original = seed(client, ledger, AccountIds.hubCash(ledger), AccountCode.HUB_CASH);

            try (final var engine = new TigerBeetleWalletOperationEngine(settings)) {

                final var cash = check(client, ledger, AccountIds.hubCash(ledger), AccountCode.HUB_CASH);

                assertEquals(original, cash.getTimestamp());
                check(client, ledger, AccountIds.hubSettlement(ledger), AccountCode.HUB_SETTLEMENT);
            }
        }
    }

    @Test
    void rejectsConflictingHubBeforeCreatingOtherAccount() throws Exception {

        final var settings = settings(904);
        final var ledger = settings.ledger();

        try (final var client = settings.openClient()) {

            seed(client, ledger, AccountIds.hubSettlement(ledger), AccountCode.HUB_CASH);

            assertThrows(IllegalStateException.class, () -> new TigerBeetleWalletOperationEngine(settings));
            assertEquals(0, client.lookupAccounts(new IdBatch(UInt128.asBytes(AccountIds.hubCash(ledger)))).getLength());
        }
    }

    @Test
    void partialWalletRollsBackLinkedCreation() throws Exception {

        final var settings = settings(905);
        final var ledger = settings.ledger();

        try (final var client = settings.openClient();
             final var engine = new TigerBeetleWalletOperationEngine(settings)) {

            seed(client, ledger, AccountIds.position(WALLET, ledger), AccountCode.POSITION);

            assertThrows(IllegalStateException.class, () -> engine.account().create(WALLET, null, null, null));

            final var remaining = new IdBatch(
                UInt128.asBytes(AccountIds.cash(WALLET, ledger)),
                UInt128.asBytes(AccountIds.liquidity(WALLET, ledger)),
                UInt128.asBytes(AccountIds.settledPosition(WALLET, ledger)));

            assertEquals(0, client.lookupAccounts(remaining).getLength());
        }
    }

    private static WalletDbSettings settings(final int ledger) {

        return new WalletDbSettings(BigInteger.ZERO,
            List.of(System.getProperty("tigerbeetle.emptyReplica")), ledger);
    }

    private static long create(final WalletDbSettings settings) {

        try (final var engine = new TigerBeetleWalletOperationEngine(settings)) {
            return engine.account().create(WALLET, "tag", "Wallet name longer than sixteen bytes", null);
        } catch (final DuplicateWalletIdException exception) {
            return 0;
        }
    }

    private static long seed(final Client client, final int ledger, final BigInteger id,
                             final AccountCode role) throws InterruptedException {

        final var batch = new AccountBatch(1);
        batch.add();
        batch.setId(UInt128.asBytes(id));
        batch.setLedger(ledger);
        batch.setFlags(role.flags());
        batch.setCode(role.code());

        final var result = client.createAccounts(batch);

        assertTrue(result.next());
        assertEquals(CreateAccountStatus.Created, result.getStatus());

        return result.getTimestamp();
    }

    private static AccountBatch check(final Client client, final int ledger, final BigInteger id,
                                      final AccountCode role) throws InterruptedException {

        final var accounts = client.lookupAccounts(new IdBatch(UInt128.asBytes(id)));

        assertTrue(accounts.next());
        assertEquals(ledger, accounts.getLedger());
        assertEquals(role.code(), accounts.getCode());
        assertEquals(role.flags(), accounts.getFlags() & ~AccountFlags.LINKED);

        assertEquals(BigInteger.ZERO, accounts.getCreditsPosted());
        assertEquals(BigInteger.ZERO, accounts.getDebitsPosted());
        assertEquals(BigInteger.ZERO, accounts.getCreditsPending());
        assertEquals(BigInteger.ZERO, accounts.getDebitsPending());

        return accounts;
    }
}
