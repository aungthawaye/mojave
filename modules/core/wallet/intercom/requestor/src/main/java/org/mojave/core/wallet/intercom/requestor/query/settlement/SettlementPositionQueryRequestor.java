package org.mojave.core.wallet.intercom.requestor.query.settlement;

import org.mojave.core.wallet.contract.query.settlement.SettlementPositionQuery;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementPosition;
import org.mojave.core.wallet.intercom.requestor.WalletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SettlementPositionQueryRequestor implements SettlementPositionQuery {

    private final WalletRequest request;

    @Override
    public SettlementPosition get(final Input input) {

        return this.request.send(SUBJECT_NAME, input, SettlementPosition.class);
    }
}
