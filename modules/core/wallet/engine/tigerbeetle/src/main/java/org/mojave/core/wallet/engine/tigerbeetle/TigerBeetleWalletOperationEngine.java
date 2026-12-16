package org.mojave.core.wallet.engine.tigerbeetle;

import com.tigerbeetle.Client;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.functions.LiquidityFunction.LiquidityReceipt;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.Ledger;
import com.tigerbeetle.UInt128;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.engine.tigerbeetle.operation.AccountOperationsHandler;
import org.mojave.core.wallet.engine.tigerbeetle.operation.LiquidityOperationsHandler;
import org.mojave.core.wallet.engine.tigerbeetle.operation.PositionOperationsHandler;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigInteger;
import java.util.List;
import java.util.Objects;

public final class TigerBeetleWalletOperationEngine implements WalletOperationEngine, AutoCloseable {

    private final Client client;

    private final AccountOperationsHandler accountOperations;

    private final LiquidityOperationsHandler liquidityOperations;

    private final PositionOperationsHandler positionOperations;

    private final Ledger ledger;

    private boolean closed;

    public TigerBeetleWalletOperationEngine(final WalletDbSettings settings) {

        this.client = settings.openClient();

        try {

            this.ledger = new Ledger(this.client, settings.ledger());
            this.ledger.hub().initialize();

            this.accountOperations = new AccountOperationsHandler(this.ledger);
            this.liquidityOperations = new LiquidityOperationsHandler(this.ledger);
            this.positionOperations = new PositionOperationsHandler(this.ledger);
        } catch (final RuntimeException | Error exception) {

            this.client.close();

            throw exception;
        }
    }

    @Override
    public AccountOperations account() {

        return this.accountOperations;
    }

    @Override
    public PositionOperations position() {

        return this.positionOperations;
    }

    @Override
    public LiquidityOperationsHandler liquidity() {

        return this.liquidityOperations;
    }

    public CashReceipt recoverCashReceipt(final WalletId walletId, final WalletOperationId operation)
        throws InterruptedException {

        final var receipt = this.ledger.wallet(walletId).recoverCashReceipt(operation);

        return new CashReceipt(receipt.operationId(), receipt.previousBalance(),
            receipt.currentBalance(), receipt.actionAt());
    }

    public LiquidityReceipt recoverLiquidityReceipt(final WalletId walletId, final WalletOperationId operation)
        throws InterruptedException {

        return this.ledger.wallet(walletId).recoverLiquidityReceipt(operation);
    }

    @Override
    public synchronized void close() {

        if (this.closed) {
            return;
        }

        this.client.close();
        this.closed = true;
    }

    public record WalletDbSettings(BigInteger clusterId, List<String> replicaAddresses, int ledger) {

        public WalletDbSettings {

            Objects.requireNonNull(clusterId, "clusterId");

            if (clusterId.signum() < 0 || clusterId.bitLength() > 128) {
                throw new IllegalArgumentException("Cluster ID must fit an unsigned 128-bit integer.");
            }

            replicaAddresses = List.copyOf(replicaAddresses);

            if (replicaAddresses.isEmpty() || replicaAddresses.stream().anyMatch(String::isBlank)) {
                throw new IllegalArgumentException("Provide at least one replica address and no blank entries.");
            }

            if (ledger == 0) {
                throw new IllegalArgumentException("Ledger must be nonzero.");
            }
        }

        Client openClient() {

            return new Client(
                UInt128.asBytes(this.clusterId),
                this.replicaAddresses.toArray(String[]::new));
        }
    }
}
