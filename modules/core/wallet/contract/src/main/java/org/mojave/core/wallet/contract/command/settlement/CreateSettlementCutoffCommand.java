package org.mojave.core.wallet.contract.command.settlement;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoff;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import java.util.Objects;

public interface CreateSettlementCutoffCommand {

    String SUBJECT_NAME = "sub-wallet.create-settlement-cutoff-command";
    String TOPIC_NAME = "tp-wallet.create-settlement-cutoff-command";

    SettlementCutoff execute(Input input);

    record Input(SettlementWindowId windowId) {

        public Input {

            Objects.requireNonNull(windowId, "windowId");
        }
    }
}
