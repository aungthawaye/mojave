package org.mojave.core.wallet.engine.tigerbeetle.operation;

import org.mojave.core.wallet.contract.command.position.CutoffId;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CutoffReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.PositionOperations;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletBalance;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CutoffPositionReceipt;
import java.math.BigDecimal;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.Ledger;

public final class PositionOperationsHandler implements PositionOperations {

    private final Ledger ledger;

    public PositionOperationsHandler(final Ledger ledger) {

        this.ledger = ledger;
    }

    @Override
    public CutoffReceipt cutoff(final CutoffId cutoffId) {

        final var receipt = this.ledger.cutoff(cutoffId);
        final var positions = receipt.positions().stream()
            .map(row -> new CutoffPositionReceipt(row.walletId(), row.openingPosition(), row.closingPosition(),
                row.payable(), row.receivable()))
            .toList();

        return new CutoffReceipt(receipt.cutoffId(), receipt.previousCutoffId(), receipt.timestamp(),
            receipt.cutoffAt(), receipt.totalPayable(), receipt.totalReceivable(), positions);
    }

    @Override
    public WalletBalance balance(final WalletId walletId) throws WalletIdNotFoundException {

        final var receipt = this.ledger.wallet(walletId).balance();

        return new WalletBalance(receipt.walletId(), receipt.cash(), receipt.liquidity(),
            receipt.reserved(), receipt.position(), receipt.timestamp());
    }

    @Override
    public WalletBalance snapshot(final WalletId walletId, final long timestamp) throws WalletIdNotFoundException {

        final var receipt = this.ledger.wallet(walletId).snapshot(timestamp);

        return new WalletBalance(receipt.walletId(), receipt.cash(), receipt.liquidity(),
            receipt.reserved(), receipt.position(), receipt.timestamp());
    }

    @Override
    public BigDecimal positionAt(final WalletId walletId, final long timestamp) throws WalletIdNotFoundException {

        return this.ledger.wallet(walletId).positionAt(timestamp);
    }
}
