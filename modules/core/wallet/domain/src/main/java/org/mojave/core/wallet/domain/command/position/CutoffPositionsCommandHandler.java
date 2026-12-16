package org.mojave.core.wallet.domain.command.position;

import lombok.RequiredArgsConstructor;
import org.mojave.core.wallet.contract.command.position.CutoffPositionsCommand;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.domain.repository.CutoffHistoryRepository;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

@Service
@Primary
@RequiredArgsConstructor
public class CutoffPositionsCommandHandler implements CutoffPositionsCommand {

    private final WalletOperationEngine engine;
    private final CutoffHistoryRepository history;

    @Override
    public Output execute(final Input input) {

        final var receipt = this.engine.position().cutoff(input.cutoffId());

        this.history.save(receipt);

        final var positions = receipt.positions().stream()
            .map(row -> new Position(row.walletId(), row.payable(), row.receivable()))
            .toList();

        return new Output(receipt.cutoffId(), positions);
    }
}
