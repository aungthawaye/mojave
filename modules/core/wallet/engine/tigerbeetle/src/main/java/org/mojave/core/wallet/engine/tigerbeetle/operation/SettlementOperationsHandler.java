package org.mojave.core.wallet.engine.tigerbeetle.operation;

import com.tigerbeetle.Client;
import com.tigerbeetle.CreateTransferStatus;
import com.tigerbeetle.IdBatch;
import com.tigerbeetle.TransferBatch;
import com.tigerbeetle.UInt128;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.PositionOperations;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoff;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoffNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.contract.engine.WindowSettlementOperations;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferCode;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferIds;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;

import java.math.BigInteger;
import java.time.Instant;

public final class SettlementOperationsHandler extends WindowSettlementOperations {

    private final Client client;
    private final int ledger;

    public SettlementOperationsHandler(final Client client, final int ledger, final PositionOperations positions) {

        super(positions, new TigerBeetleSettlementJournal(client, ledger));

        this.client = client;
        this.ledger = ledger;
    }

    @Override
    public SettlementCutoff cutoff(final SettlementWindowId windowId) {

        final var operation = TransferIds.settlementCutoff(this.ledger, windowId);
        final var marker = new TransferBatch(1);
        marker.add();
        marker.setId(UInt128.asBytes(operation.id()));
        marker.setLedger(this.ledger);
        marker.setDebitAccountId(UInt128.asBytes(AccountIds.hubCash(this.ledger)));
        marker.setCreditAccountId(UInt128.asBytes(AccountIds.hubSettlement(this.ledger)));
        marker.setAmount(BigInteger.ZERO);
        marker.setCode(TransferCode.SETTLEMENT_CUTOFF.code());
        marker.setUserData64(windowId.getId());

        try {

            final var result = this.client.createTransfers(marker);

            if (!result.next()) {
                throw new IllegalStateException("Missing cutoff result for " + windowId);
            }

            if (result.getStatus() == CreateTransferStatus.Created) {
                return cutoffAt(windowId, operation, result.getTimestamp());
            }

            if (result.getStatus() == CreateTransferStatus.Exists) {
                return this.lookupCutoff(windowId);
            }

            throw new IllegalStateException("Cutoff failed for " + windowId + " with " + result.getStatus());
        } catch (final SettlementCutoffNotFoundException exception) {
            throw new IllegalStateException("Missing existing cutoff for " + windowId, exception);
        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Unknown cutoff outcome for " + windowId, exception);
        }
    }

    @Override
    public SettlementCutoff lookupCutoff(final SettlementWindowId windowId) throws SettlementCutoffNotFoundException {

        return lookupCutoff(this.client, this.ledger, windowId);
    }

    static SettlementCutoff lookupCutoff(final Client client, final int ledger, final SettlementWindowId windowId)
        throws SettlementCutoffNotFoundException {

        final var operation = TransferIds.settlementCutoff(ledger, windowId);

        try {

            final var marker = client.lookupTransfers(new IdBatch(UInt128.asBytes(operation.id())));

            if (!marker.next()) {
                throw new SettlementCutoffNotFoundException(windowId);
            }

            if (marker.getLedger() != ledger || marker.getCode() != TransferCode.SETTLEMENT_CUTOFF.code() ||
                marker.getAmount().signum() != 0 || marker.getFlags() != 0 || marker.getUserData64() != windowId.getId() ||
                marker.getUserData32() != 0 || UInt128.asBigInteger(marker.getUserData128()).signum() != 0 ||
                !UInt128.asBigInteger(marker.getDebitAccountId()).equals(AccountIds.hubCash(ledger)) ||
                !UInt128.asBigInteger(marker.getCreditAccountId()).equals(AccountIds.hubSettlement(ledger))) {
                throw new IllegalStateException("Conflicting cutoff marker for " + windowId);
            }

            return cutoffAt(windowId, operation, marker.getTimestamp());
        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Interrupted reading cutoff for " + windowId, exception);
        }
    }

    private static SettlementCutoff cutoffAt(final SettlementWindowId windowId,
                                             final WalletOperationId operation, final long timestamp) {

        return new SettlementCutoff(windowId, operation, timestamp, Instant.ofEpochSecond(0, timestamp));
    }
}
