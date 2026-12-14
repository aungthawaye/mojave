package org.mojave.core.wallet.intercom.requestor.command.settlement;

import org.mojave.core.wallet.contract.command.settlement.CreateSettlementCutoffCommand;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoff;
import org.mojave.core.wallet.intercom.requestor.WalletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CreateSettlementCutoffCommandRequestor implements CreateSettlementCutoffCommand {

    private final WalletRequest request;

    @Override
    public SettlementCutoff execute(final Input input) {

        return this.request.send(SUBJECT_NAME, input, SettlementCutoff.class);
    }
}
