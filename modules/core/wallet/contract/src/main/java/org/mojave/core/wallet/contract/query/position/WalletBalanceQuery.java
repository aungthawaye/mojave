package org.mojave.core.wallet.contract.query.position;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletBalance;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import java.util.Objects;

public interface WalletBalanceQuery {

    String SUBJECT_NAME = "sub-wallet.wallet-balance-query";

    WalletBalance get(Input input);

    record Input(WalletId walletId, long timestamp) {

        public Input {

            Objects.requireNonNull(walletId, "walletId");

            if (timestamp < 0) {
                throw new IllegalArgumentException("Use zero for live balances or a positive engine timestamp.");
            }
        }
    }
}
