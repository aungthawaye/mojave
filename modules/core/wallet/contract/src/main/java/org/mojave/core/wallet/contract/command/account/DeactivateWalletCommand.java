package org.mojave.core.wallet.contract.command.account;

import jakarta.validation.Valid;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

public interface DeactivateWalletCommand {

    String SUBJECT_NAME = "sub-wallet.deactivate-wallet-command";

    String TOPIC_NAME = "tp-wallet.deactivate-wallet-command";

    Output execute(@NotNull @Valid Input input);

    record Input(@JsonProperty(required = true) @NotNull WalletId walletId) { }

    record Output() { }

}
