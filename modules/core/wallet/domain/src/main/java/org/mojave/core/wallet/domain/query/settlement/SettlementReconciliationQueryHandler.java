package org.mojave.core.wallet.domain.query.settlement;

import org.mojave.core.wallet.contract.query.settlement.SettlementReconciliationQuery;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReconciliation;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.domain.component.WalletCall;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

@Service
@Primary
@RequiredArgsConstructor
public class SettlementReconciliationQueryHandler implements SettlementReconciliationQuery {

    private final WalletOperationEngine engine;

    @Override
    public SettlementReconciliation get(final Input input) {

        return WalletCall.read(() -> this.engine.settlement().reconcile(input.previousWindowId(),
                input.currentWindowId(), input.walletIds()));
    }
}
