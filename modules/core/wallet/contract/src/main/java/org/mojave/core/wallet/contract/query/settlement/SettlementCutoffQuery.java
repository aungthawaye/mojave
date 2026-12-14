package org.mojave.core.wallet.contract.query.settlement;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoff;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import java.util.Objects;

public interface SettlementCutoffQuery {

    String SUBJECT_NAME = "sub-wallet.settlement-cutoff-query";

    SettlementCutoff get(Input input);

    record Input(SettlementWindowId windowId) {

        public Input {

            Objects.requireNonNull(windowId, "windowId");
        }
    }
}
