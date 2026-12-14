package org.mojave.core.wallet.domain.command.settlement;

import org.mojave.core.wallet.contract.command.settlement.SettleReceivableCommand;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.domain.component.WalletCall;
import org.mojave.core.wallet.domain.component.WalletHistoryRecovery;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

@Service
@Primary
@RequiredArgsConstructor
public class SettleReceivableCommandHandler implements SettleReceivableCommand {

    private final WalletOperationEngine engine;

    private final WalletHistoryRecovery recovery;

    @Override
    public SettlementReceipt execute(final Input input) {

        return this.recovery.settlement(input.walletId(), input.currentWindowId(),
            () -> this.engine.settlement().settleReceivable(input.walletId(), input.previousWindowId(),
                input.currentWindowId(), input.amount()));
    }
}
