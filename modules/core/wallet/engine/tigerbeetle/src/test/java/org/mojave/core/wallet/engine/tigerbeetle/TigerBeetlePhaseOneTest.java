package org.mojave.core.wallet.engine.tigerbeetle;

import com.tigerbeetle.AccountFlags;
import com.tigerbeetle.IdBatch;
import com.tigerbeetle.UInt128;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.engine.tigerbeetle.TigerBeetleWalletOperationEngine.WalletDbSettings;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountCode;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.support.Amounts;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferCode;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferIds;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TigerBeetlePhaseOneTest {

    private static final int LEDGER = 104;
    private static final BigInteger LIMIT = BigInteger.ONE.shiftLeft(128);
    private static final List<String> ADDRESSES = List.of("127.0.0.1:3000");

    @Test
    void validatesSettingsAndCopiesAddresses() {

        final var addresses = new ArrayList<>(ADDRESSES);
        final var settings = new WalletDbSettings(LIMIT.subtract(BigInteger.ONE), addresses, LEDGER);

        addresses.clear();

        assertEquals(ADDRESSES, settings.replicaAddresses());
        assertThrows(UnsupportedOperationException.class, () -> settings.replicaAddresses().clear());

        assertThrows(IllegalArgumentException.class, () -> new WalletDbSettings(LIMIT, ADDRESSES, LEDGER));
        assertThrows(IllegalArgumentException.class, () -> new WalletDbSettings(BigInteger.ONE.negate(), ADDRESSES, LEDGER));
        assertThrows(IllegalArgumentException.class, () -> new WalletDbSettings(BigInteger.ZERO, List.of(), LEDGER));
        assertThrows(IllegalArgumentException.class, () -> new WalletDbSettings(BigInteger.ZERO, List.of(" "), LEDGER));
        assertThrows(IllegalArgumentException.class, () -> new WalletDbSettings(BigInteger.ZERO, ADDRESSES, 0));
    }

    @Test
    @EnabledIfSystemProperty(named = "tigerbeetle.emptyReplica", matches = ".+")
    void closesNativeClientTwice() {

        final var addresses = List.of(System.getProperty("tigerbeetle.emptyReplica"));
        final var settings = new WalletDbSettings(BigInteger.ZERO, addresses, 901);
        final var engine = new TigerBeetleWalletOperationEngine(settings);

        engine.close();
        engine.close();
    }

    @Test
    @EnabledIfSystemProperty(named = "tigerbeetle.emptyReplica", matches = ".+")
    void looksUpHubOnEmptyReplica() throws InterruptedException {

        final var addresses = List.of(System.getProperty("tigerbeetle.emptyReplica"));
        final var settings = new WalletDbSettings(BigInteger.ZERO, addresses, LEDGER);
        final var ids = new IdBatch(UInt128.asBytes(AccountIds.hubCash(settings.ledger())));

        try (final var client = settings.openClient()) {

            final var accounts = client.lookupAccounts(ids);

            assertEquals(0, accounts.getLength());
        }
    }

    @Test
    void preservesAccountLayoutAndOwnerBits() {

        final var wallet = new WalletId(42);

        assertEquals("6803e90000000000000000", AccountIds.hubCash(LEDGER).toString(16));
        assertEquals("6803ea0000000000000000", AccountIds.hubSettlement(LEDGER).toString(16));
        assertEquals("6807d1000000000000002a", AccountIds.cash(wallet, LEDGER).toString(16));
        assertEquals("6807d2000000000000002a", AccountIds.liquidity(wallet, LEDGER).toString(16));
        assertEquals("6807d3000000000000002a", AccountIds.position(wallet, LEDGER).toString(16));
        assertEquals("6807d4000000000000002a", AccountIds.settledPosition(wallet, LEDGER).toString(16));

        assertEquals("ffffffff07d1ffffffffffffffff", AccountIds.cash(new WalletId(-1), -1).toString(16));
        assertNotEquals(AccountIds.cash(wallet, LEDGER), AccountIds.cash(wallet, 840));
        assertThrows(IllegalArgumentException.class, () -> AccountIds.hubCash(0));
    }

    @Test
    void restrictsOnlySpendableAccounts() {

        final var restricted = AccountFlags.HISTORY | AccountFlags.DEBITS_MUST_NOT_EXCEED_CREDITS;

        assertEquals(restricted, AccountCode.CASH.flags());
        assertEquals(restricted, AccountCode.LIQUIDITY.flags());

        for (final var role : List.of(AccountCode.HUB_CASH, AccountCode.HUB_SETTLEMENT,
            AccountCode.POSITION, AccountCode.SETTLED_POSITION)) {
            assertEquals(AccountFlags.HISTORY, role.flags());
        }

        assertEquals(List.of(1001, 1002, 1003, 1004, 2001, 2002, 3001, 3002, 3003, 3004),
            Arrays.stream(TransferCode.values()).map(TransferCode::code).toList());
    }

    @Test
    void derivesDistinctRepeatableLegIds() {

        final var reservation = TransferIds.newReservation();
        final var operation = TransferIds.newOperation();

        final var ids = Set.of(operation.id(), reservation.id(),
            TransferIds.pendingSend(reservation), TransferIds.pendingReceive(reservation),
            TransferIds.commitSend(reservation), TransferIds.commitReceive(reservation));

        assertEquals(6, ids.size());

        for (final var id : ids) {
            assertTrue(id.signum() > 0 && id.compareTo(LIMIT.subtract(BigInteger.ONE)) < 0);
            assertEquals(id, UInt128.asBigInteger(UInt128.asBytes(id)));
        }

        assertEquals(TransferIds.pendingSend(reservation),
            TransferIds.pendingSend(new WalletOperationId(reservation.id())));
        assertNotEquals(reservation, TransferIds.newReservation());
        assertThrows(IllegalArgumentException.class, () -> TransferIds.pendingSend(operation));
        assertThrows(IllegalArgumentException.class,
            () -> TransferIds.pendingSend(new WalletOperationId(LIMIT.add(BigInteger.TWO))));
    }

    @Test
    void convertsWithoutRounding() {

        final var maximum = BigInteger.TEN.pow(34).subtract(BigInteger.ONE);

        assertEquals(BigInteger.ONE, Amounts.toUnits(new BigDecimal("0.0001")));
        assertEquals(BigInteger.valueOf(10001234), Amounts.toUnits(new BigDecimal("1000.12340")));
        assertEquals(maximum, Amounts.toUnits(Amounts.fromUnits(maximum)));
        assertEquals(new BigDecimal("-0.0001"), Amounts.fromUnits(BigInteger.ONE.negate()));

        for (final var invalid : List.of("0", "-1", "0.00001", "1E30", "1E100000000")) {
            assertThrows(IllegalArgumentException.class, () -> Amounts.toUnits(new BigDecimal(invalid)));
        }
    }
}
