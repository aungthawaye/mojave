package org.mojave.core.wallet.intercom.requestor.query.settlement;

import org.mojave.core.wallet.contract.query.settlement.WalletSettlementQuery;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReceipt;
import org.mojave.core.wallet.intercom.requestor.WalletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class WalletSettlementQueryRequestor implements WalletSettlementQuery {

    private final WalletRequest request;

    @Override
    public SettlementReceipt get(final Input input) {

        return this.request.send(SUBJECT_NAME, input, SettlementReceipt.class);
    }
}
