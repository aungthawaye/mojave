package org.mojave.core.wallet.contract.command.account;

import jakarta.validation.Valid;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.wallet.WalletOwnerId;

public interface CreateWalletCommand {

    String SUBJECT_NAME = "sub-wallet.create-wallet-command";

    String TOPIC_NAME = "tp-wallet.create-wallet-command";

    Output execute(@NotNull @Valid Input input);

    record Input(@JsonProperty(required = true) @NotNull WalletOwnerId walletOwnerId,
                 @JsonProperty(required = true) @NotNull Currency currency,
                 @JsonProperty(required = true) @NotNull @NotBlank String name,
                 String tag) { }

    record Output(WalletId walletId) { }

}
