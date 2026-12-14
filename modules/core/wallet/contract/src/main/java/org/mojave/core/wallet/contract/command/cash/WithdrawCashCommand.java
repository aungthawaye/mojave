package org.mojave.core.wallet.contract.command.cash;

import jakarta.validation.Valid;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.identifier.wallet.WithdrawId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;

public interface WithdrawCashCommand {

    String SUBJECT_NAME = "sub-wallet.withdraw-cash-command";

    String TOPIC_NAME = "tp-wallet.withdraw-cash-command";

    Output execute(@NotNull @Valid Input input);

    record Input(@JsonProperty(required = true) @NotNull WalletId walletId,
                 @JsonProperty(required = true) @NotNull Currency currency,
                 @JsonProperty(required = true) @NotNull BigDecimal amount,
                 String userData1,
                 String userData2,
                 String userData3) { }

    record Output(WithdrawId withdrawId) { }

}
