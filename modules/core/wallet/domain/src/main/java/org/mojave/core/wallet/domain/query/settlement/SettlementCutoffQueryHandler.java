package org.mojave.core.wallet.domain.query.settlement;

import org.mojave.core.wallet.contract.query.settlement.SettlementCutoffQuery;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoff;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.domain.component.WalletCall;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

@Service
@Primary
@RequiredArgsConstructor
public class SettlementCutoffQueryHandler implements SettlementCutoffQuery {

    private final WalletOperationEngine engine;

    @Override
    public SettlementCutoff get(final Input input) {

        return WalletCall.read(() -> this.engine.settlement().lookupCutoff(input.windowId()));
    }
}
