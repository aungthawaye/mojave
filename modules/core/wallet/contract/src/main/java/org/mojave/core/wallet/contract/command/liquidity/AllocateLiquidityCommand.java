package org.mojave.core.wallet.contract.command.liquidity;

import jakarta.validation.Valid;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import org.mojave.scheme.rule.identifier.wallet.EngineOperationId;
import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;

public interface AllocateLiquidityCommand {

    String SUBJECT_NAME = "sub-wallet.allocate-liquidity-command";

    String TOPIC_NAME = "tp-wallet.allocate-liquidity-command";

    Output execute(@NotNull @Valid Input input);

    record Input(@JsonProperty(required = true) @NotNull WalletId walletId,
                 @JsonProperty(required = true) @NotNull Currency currency,
                 @JsonProperty(required = true) @NotNull BigDecimal amount,
                 String userData1,
                 String userData2,
                 String userData3) { }

    record Output(EngineOperationId engineOperationId) { }

}
