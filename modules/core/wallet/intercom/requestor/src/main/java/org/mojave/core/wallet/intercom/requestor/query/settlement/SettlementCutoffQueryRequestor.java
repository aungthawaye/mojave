package org.mojave.core.wallet.intercom.requestor.query.settlement;

import org.mojave.core.wallet.contract.query.settlement.SettlementCutoffQuery;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoff;
import org.mojave.core.wallet.intercom.requestor.WalletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SettlementCutoffQueryRequestor implements SettlementCutoffQuery {

    private final WalletRequest request;

    @Override
    public SettlementCutoff get(final Input input) {

        return this.request.send(SUBJECT_NAME, input, SettlementCutoff.class);
    }
}
