package org.mojave.core.wallet.contract.command.position;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

public interface CutoffPositionsCommand {

    String SUBJECT_NAME = "sub-wallet.cutoff-positions-command";

    Output execute(Input input);

    record Input(CutoffId cutoffId) {

        public Input {

            Objects.requireNonNull(cutoffId, "cutoffId");
        }
    }

    record Output(CutoffId cutoffId, @JsonInclude(JsonInclude.Include.ALWAYS) List<Position> positions) {

        public Output {

            positions = List.copyOf(positions);
        }
    }

    record Position(WalletId walletId, BigDecimal payable, BigDecimal receivable) { }
}
