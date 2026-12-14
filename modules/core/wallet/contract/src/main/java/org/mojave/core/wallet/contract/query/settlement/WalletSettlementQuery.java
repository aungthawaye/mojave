package org.mojave.core.wallet.contract.query.settlement;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReceipt;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import java.util.Objects;

public interface WalletSettlementQuery {

    String SUBJECT_NAME = "sub-wallet.wallet-settlement-query";

    SettlementReceipt get(Input input);

    record Input(WalletId walletId,
                 SettlementWindowId currentWindowId) {

        public Input {

            Objects.requireNonNull(walletId, "walletId");
            Objects.requireNonNull(currentWindowId, "currentWindowId");
        }
    }
}
