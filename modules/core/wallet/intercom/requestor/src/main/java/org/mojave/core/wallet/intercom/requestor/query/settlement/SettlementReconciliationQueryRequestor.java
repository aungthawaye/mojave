package org.mojave.core.wallet.intercom.requestor.query.settlement;

import org.mojave.core.wallet.contract.query.settlement.SettlementReconciliationQuery;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReconciliation;
import org.mojave.core.wallet.intercom.requestor.WalletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SettlementReconciliationQueryRequestor implements SettlementReconciliationQuery {

    private final WalletRequest request;

    @Override
    public SettlementReconciliation get(final Input input) {

        return this.request.send(SUBJECT_NAME, input, SettlementReconciliation.class);
    }
}
