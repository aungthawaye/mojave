package org.mojave.core.wallet.contract.command.settlement;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReceipt;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.mojave.core.wallet.contract.engine.WalletAmount;
import java.math.BigDecimal;
import java.util.Objects;

public interface SettleReceivableCommand {

    String SUBJECT_NAME = "sub-wallet.settle-receivable-command";
    String TOPIC_NAME = "tp-wallet.settle-receivable-command";

    SettlementReceipt execute(Input input);

    record Input(WalletId walletId, SettlementWindowId previousWindowId,
                 SettlementWindowId currentWindowId, BigDecimal amount) {

        public Input {

            Objects.requireNonNull(walletId, "walletId");
            Objects.requireNonNull(previousWindowId, "previousWindowId");
            Objects.requireNonNull(currentWindowId, "currentWindowId");
            amount = WalletAmount.normalize(amount);

            if (previousWindowId.equals(currentWindowId)) {
                throw new IllegalArgumentException("Settlement windows must differ.");
            }
        }
    }
}
