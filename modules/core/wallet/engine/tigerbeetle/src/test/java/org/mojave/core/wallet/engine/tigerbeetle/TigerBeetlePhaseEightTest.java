package org.mojave.core.wallet.engine.tigerbeetle;

import com.tigerbeetle.CreateTransferStatus;
import com.tigerbeetle.IdBatch;
import com.tigerbeetle.TransferBatch;
import com.tigerbeetle.UInt128;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementConflictException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementNotFoundException;
import org.mojave.core.wallet.engine.tigerbeetle.TigerBeetleWalletOperationEngine.WalletDbSettings;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferCode;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferIds;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "tigerbeetle.emptyReplica", matches = ".+")
class TigerBeetlePhaseEightTest {

    @Test
    void conflictingOrderMarkerCannotLeaveAnUnlinkedSettlement() throws Exception {

        final var ledger = 923;
        final var settings = new WalletDbSettings(BigInteger.ZERO,
            List.of(System.getProperty("tigerbeetle.emptyReplica")), ledger);
        final var source = new WalletId(12);
        final var destination = new WalletId(34);
        final var previous = new SettlementWindowId(11);
        final var current = new SettlementWindowId(12);

        try (final var engine = new TigerBeetleWalletOperationEngine(settings);
             final var client = settings.openClient()) {

            final var operations = engine.liquidity();
            final var settlement = engine.settlement();

            engine.account().create(source, null, null, null);
            engine.account().create(destination, null, null, null);
            operations.deposit(source, BigDecimal.ONE, null, null, null);
            operations.allocate(source, BigDecimal.ONE, null, null, null);
            settlement.cutoff(previous);
            operations.commit(operations.reserve(source, destination, BigDecimal.ONE, null, null, null));
            settlement.cutoff(current);

            // Occupy the order ID with an unrelated zero-value Hub marker.
            final var conflict = new TransferBatch(1);
            conflict.add();
            conflict.setId(UInt128.asBytes(TransferIds.settlementOrder(ledger, source, 0).id()));
            conflict.setLedger(ledger);
            conflict.setCode(TransferCode.SETTLEMENT_CUTOFF.code());
            conflict.setDebitAccountId(UInt128.asBytes(AccountIds.hubCash(ledger)));
            conflict.setCreditAccountId(UInt128.asBytes(AccountIds.hubSettlement(ledger)));

            final var result = client.createTransfers(conflict);

            assertTrue(result.next());
            assertEquals(CreateTransferStatus.Created, result.getStatus());
            assertThrows(SettlementConflictException.class,
                () -> settlement.settlePayable(source, previous, current, BigDecimal.ONE));
            assertThrows(SettlementNotFoundException.class, () -> settlement.lookupSettlement(source, current));

            final var id = TransferIds.settlement(ledger, current, source);
            final var records = client.lookupTransfers(new IdBatch(UInt128.asBytes(id.id())));

            assertEquals(0, records.getLength());
            assertEquals(0, engine.position().balance(source).settledPosition().signum());
        }
    }
}
