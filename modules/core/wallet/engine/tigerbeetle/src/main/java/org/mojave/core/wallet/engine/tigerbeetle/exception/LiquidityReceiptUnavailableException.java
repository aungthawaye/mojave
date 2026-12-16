package org.mojave.core.wallet.engine.tigerbeetle.exception;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;

/** The transfer posted successfully. Recover its receipt without repeating the transfer. */
public final class LiquidityReceiptUnavailableException extends IllegalStateException {

    private final WalletOperationId operationId;

    public LiquidityReceiptUnavailableException(final WalletOperationId operationId, final long timestamp, final Throwable cause) {

        super("Liquidity operation " + operationId.id() + " posted at " + timestamp + " but receipt lookup failed.", cause);

        this.operationId = operationId;
    }

    public WalletOperationId operationId() {

        return this.operationId;
    }
}
