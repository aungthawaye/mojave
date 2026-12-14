package org.mojave.core.wallet.engine.tigerbeetle;

import com.tigerbeetle.CreateTransferStatus;
import com.tigerbeetle.IdBatch;
import com.tigerbeetle.TransferBatch;
import com.tigerbeetle.UInt128;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoff;
import org.mojave.core.wallet.engine.tigerbeetle.TigerBeetleWalletOperationEngine.WalletDbSettings;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferCode;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferIds;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;

import java.math.BigInteger;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "tigerbeetle.emptyReplica", matches = ".+")
class TigerBeetlePhaseSevenTest {

    @Test
    void recoversMarkerAcrossRestartWithoutMovingHubFunds() throws Exception {

        final var window = new SettlementWindowId(42);
        final var settings = settings(921);
        final SettlementCutoff original;

        try (final var engine = new TigerBeetleWalletOperationEngine(settings)) {
            original = engine.settlement().cutoff(window);
        }

        try (final var engine = new TigerBeetleWalletOperationEngine(settings);
             final var client = settings.openClient()) {

            assertEquals(original, engine.settlement().lookupCutoff(window));
            assertEquals(original, engine.settlement().cutoff(window));
            assertEquals(Instant.ofEpochSecond(0, original.timestamp()), original.actionAt());

            final var markers = client.lookupTransfers(new IdBatch(UInt128.asBytes(original.walletOperationId().id())));

            assertTrue(markers.next());
            assertEquals(TransferCode.SETTLEMENT_CUTOFF.code(), markers.getCode());
            assertEquals(BigInteger.ZERO, markers.getAmount());
            assertEquals(original.timestamp(), markers.getTimestamp());

            final var accounts = client.lookupAccounts(new IdBatch(
                UInt128.asBytes(AccountIds.hubCash(settings.ledger())),
                UInt128.asBytes(AccountIds.hubSettlement(settings.ledger()))));

            assertEquals(2, accounts.getLength());

            while (accounts.next()) {
                assertEquals(BigInteger.ZERO, accounts.getCreditsPosted());
                assertEquals(BigInteger.ZERO, accounts.getDebitsPosted());
            }
        }
    }

    @Test
    void rejectsConflictingMarkerAndIsolatesLedgers() throws Exception {

        final var window = new SettlementWindowId(42);
        final var settings = settings(922);
        final var ledger = settings.ledger();

        try (final var engine = new TigerBeetleWalletOperationEngine(settings);
             final var client = settings.openClient()) {

            final var batch = new TransferBatch(1);
            batch.add();
            batch.setId(UInt128.asBytes(TransferIds.settlementCutoff(ledger, window).id()));
            batch.setLedger(ledger);
            batch.setDebitAccountId(UInt128.asBytes(AccountIds.hubCash(ledger)));
            batch.setCreditAccountId(UInt128.asBytes(AccountIds.hubSettlement(ledger)));
            batch.setCode(TransferCode.SETTLEMENT_CUTOFF.code());
            batch.setUserData64(99);

            final var result = client.createTransfers(batch);

            assertTrue(result.next());
            assertEquals(CreateTransferStatus.Created, result.getStatus());
            assertThrows(IllegalStateException.class, () -> engine.settlement().lookupCutoff(window));
            assertThrows(IllegalStateException.class, () -> engine.settlement().cutoff(window));
        }
    }

    private static WalletDbSettings settings(final int ledger) {

        return new WalletDbSettings(BigInteger.ZERO,
            List.of(System.getProperty("tigerbeetle.emptyReplica")), ledger);
    }
}
