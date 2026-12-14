package org.mojave.core.wallet.contract.command.transfer;

import jakarta.validation.Valid;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import org.mojave.scheme.rule.identifier.wallet.WalletUpdateId;

public interface CommitTransferCommand {

    String SUBJECT_NAME = "sub-wallet.commit-transfer-command";

    String TOPIC_NAME = "tp-wallet.commit-transfer-command";

    Output execute(@NotNull @Valid Input input);

    record Input(@JsonProperty(required = true) @NotNull WalletUpdateId walletUpdateId) { }

    record Output(WalletUpdateId walletUpdateId) { }

}
