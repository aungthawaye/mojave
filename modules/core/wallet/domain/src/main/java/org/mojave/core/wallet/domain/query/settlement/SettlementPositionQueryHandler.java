package org.mojave.core.wallet.domain.query.settlement;

import org.mojave.core.wallet.contract.query.settlement.SettlementPositionQuery;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementPosition;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.domain.component.WalletCall;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

@Service
@Primary
@RequiredArgsConstructor
public class SettlementPositionQueryHandler implements SettlementPositionQuery {

    private final WalletOperationEngine engine;

    @Override
    public SettlementPosition get(final Input input) {

        return WalletCall.read(() -> this.engine.settlement().calculate(input.walletId(), input.previousWindowId(),
                input.currentWindowId()));
    }
}
