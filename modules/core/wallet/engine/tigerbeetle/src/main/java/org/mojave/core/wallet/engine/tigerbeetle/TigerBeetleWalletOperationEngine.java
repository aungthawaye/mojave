package org.mojave.core.wallet.engine.tigerbeetle;

import com.tigerbeetle.Client;
import com.tigerbeetle.UInt128;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.engine.tigerbeetle.operation.AccountOperationsHandler;
import org.mojave.core.wallet.engine.tigerbeetle.operation.LiquidityOperationsHandler;
import org.mojave.core.wallet.engine.tigerbeetle.operation.PositionOperationsHandler;
import org.mojave.core.wallet.engine.tigerbeetle.operation.SettlementOperationsHandler;
import org.mojave.core.wallet.engine.tigerbeetle.task.CashReceiptReader;
import org.mojave.core.wallet.engine.tigerbeetle.task.CreateHubAccounts;
import org.mojave.core.wallet.engine.tigerbeetle.task.CreateWallet;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigInteger;
import java.util.List;
import java.util.Objects;

public final class TigerBeetleWalletOperationEngine implements WalletOperationEngine, AutoCloseable {

    private final Client client;

    private final AccountOperationsHandler accountOperations;

    private final LiquidityOperationsHandler liquidityOperations;

    private final PositionOperationsHandler positionOperations;

    private final SettlementOperationsHandler settlementOperations;

    private final CashReceiptReader cashReceipts;

    private boolean closed;

    public TigerBeetleWalletOperationEngine(final WalletDbSettings settings) {

        this.client = settings.openClient();

        try {

            CreateHubAccounts.execute(this.client, settings.ledger());

            this.accountOperations = new AccountOperationsHandler(
                new CreateWallet(this.client, settings.ledger()));
            this.cashReceipts = new CashReceiptReader(this.client, settings.ledger());
            this.liquidityOperations = new LiquidityOperationsHandler(this.client, settings.ledger());
            this.positionOperations = new PositionOperationsHandler(this.client, settings.ledger());
            this.settlementOperations = new SettlementOperationsHandler(this.client, settings.ledger(), this.positionOperations);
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
    public SettlementOperations settlement() {

        return this.settlementOperations;
    }

    @Override
    public LiquidityOperations liquidity() {

        return this.liquidityOperations;
    }

    public CashReceipt recoverCashReceipt(final WalletId walletId, final WalletOperationId operation)
        throws InterruptedException {

        return this.cashReceipts.recover(walletId, operation);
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
