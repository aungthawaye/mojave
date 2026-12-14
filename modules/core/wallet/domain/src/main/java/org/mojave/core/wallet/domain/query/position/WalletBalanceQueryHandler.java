package org.mojave.core.wallet.domain.query.position;

import org.mojave.core.wallet.contract.query.position.WalletBalanceQuery;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletBalance;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.domain.component.WalletCall;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

@Service
@Primary
@RequiredArgsConstructor
public class WalletBalanceQueryHandler implements WalletBalanceQuery {

    private final WalletOperationEngine engine;

    @Override
    public WalletBalance get(final Input input) {

        return WalletCall.read(() -> input.timestamp() == 0
            ? this.engine.position().balance(input.walletId())
            : this.engine.position().snapshot(input.walletId(), input.timestamp()));
    }
}
