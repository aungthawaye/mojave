package org.mojave.core.wallet.contract.command.liquidity;

import jakarta.validation.Valid;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import org.mojave.scheme.rule.identifier.wallet.EngineOperationId;
import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;

public interface ReleaseLiquidityCommand {

    String SUBJECT_NAME = "sub-wallet.release-liquidity-command";

    String TOPIC_NAME = "tp-wallet.release-liquidity-command";

    Output execute(@NotNull @Valid Input input);

    record Input(@JsonProperty(required = true) @NotNull WalletId walletId,
                 @JsonProperty(required = true) @NotNull Currency currency,
                 @JsonProperty(required = true) @NotNull BigDecimal amount) { }

    record Output(EngineOperationId engineOperationId) { }

}
