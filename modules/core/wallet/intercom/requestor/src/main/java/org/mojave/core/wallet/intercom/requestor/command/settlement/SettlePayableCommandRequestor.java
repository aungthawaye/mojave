package org.mojave.core.wallet.intercom.requestor.command.settlement;

import org.mojave.core.wallet.contract.command.settlement.SettlePayableCommand;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReceipt;
import org.mojave.core.wallet.intercom.requestor.WalletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SettlePayableCommandRequestor implements SettlePayableCommand {

    private final WalletRequest request;

    @Override
    public SettlementReceipt execute(final Input input) {

        return this.request.send(SUBJECT_NAME, input, SettlementReceipt.class);
    }
}
