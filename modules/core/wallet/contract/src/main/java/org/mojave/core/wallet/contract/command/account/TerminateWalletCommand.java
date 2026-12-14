package org.mojave.core.wallet.contract.command.account;

import jakarta.validation.Valid;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

public interface TerminateWalletCommand {

    String SUBJECT_NAME = "sub-wallet.terminate-wallet-command";

    String TOPIC_NAME = "tp-wallet.terminate-wallet-command";

    Output execute(@NotNull @Valid Input input);

    record Input(@JsonProperty(required = true) @NotNull WalletId walletId) { }

    record Output() { }

}
