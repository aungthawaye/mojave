package org.mojave.core.wallet.domain.query.settlement;

import org.mojave.core.wallet.contract.query.settlement.WalletSettlementQuery;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.domain.component.WalletCall;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

@Service
@Primary
@RequiredArgsConstructor
public class WalletSettlementQueryHandler implements WalletSettlementQuery {

    private final WalletOperationEngine engine;

    @Override
    public SettlementReceipt get(final Input input) {

        return WalletCall.read(() -> this.engine.settlement().lookupSettlement(input.walletId(),
                input.currentWindowId()));
    }
}
