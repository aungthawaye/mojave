package org.mojave.core.wallet.domain.command.settlement;

import org.mojave.core.wallet.contract.command.settlement.CreateSettlementCutoffCommand;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoff;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.domain.component.WalletCall;
import org.mojave.core.wallet.domain.component.WalletHistoryRecovery;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

@Service
@Primary
@RequiredArgsConstructor
public class CreateSettlementCutoffCommandHandler implements CreateSettlementCutoffCommand {

    private final WalletOperationEngine engine;

    private final WalletHistoryRecovery recovery;

    @Override
    public SettlementCutoff execute(final Input input) {

        return this.recovery.cutoff(input.windowId(),
            () -> this.engine.settlement().cutoff(input.windowId()));
    }
}
