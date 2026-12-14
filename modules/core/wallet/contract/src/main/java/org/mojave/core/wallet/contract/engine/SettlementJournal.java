package org.mojave.core.wallet.contract.engine;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementConflictException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoff;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementDirection;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReceipt;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;
import java.util.Optional;

public interface SettlementJournal {

    record Posting(WalletId walletId, SettlementCutoff previous, SettlementCutoff current,
                   SettlementDirection direction, BigDecimal amount, BigDecimal openingPosition) { }

    Optional<SettlementReceipt> find(WalletId walletId, SettlementWindowId currentWindowId)
        throws SettlementConflictException;

    void post(Posting posting) throws SettlementConflictException;
}
