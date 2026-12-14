package org.mojave.core.wallet.contract.query.settlement;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReconciliation;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import java.util.List;
import java.util.Objects;

public interface SettlementReconciliationQuery {

    String SUBJECT_NAME = "sub-wallet.settlement-reconciliation-query";

    SettlementReconciliation get(Input input);

    record Input(SettlementWindowId previousWindowId,
                 SettlementWindowId currentWindowId, List<WalletId> walletIds) {

        public Input {

            Objects.requireNonNull(previousWindowId, "previousWindowId");
            Objects.requireNonNull(currentWindowId, "currentWindowId");
            walletIds = List.copyOf(walletIds);

            if (previousWindowId.equals(currentWindowId)) {
                throw new IllegalArgumentException("Settlement windows must differ.");
            }
        }
    }
}
