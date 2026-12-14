package org.mojave.core.wallet.contract.query.settlement;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementPosition;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import java.util.Objects;

public interface SettlementPositionQuery {

    String SUBJECT_NAME = "sub-wallet.settlement-position-query";

    SettlementPosition get(Input input);

    record Input(WalletId walletId, SettlementWindowId previousWindowId,
                 SettlementWindowId currentWindowId) {

        public Input {

            Objects.requireNonNull(walletId, "walletId");
            Objects.requireNonNull(previousWindowId, "previousWindowId");
            Objects.requireNonNull(currentWindowId, "currentWindowId");

            if (previousWindowId.equals(currentWindowId)) {
                throw new IllegalArgumentException("Settlement windows must differ.");
            }
        }
    }
}
