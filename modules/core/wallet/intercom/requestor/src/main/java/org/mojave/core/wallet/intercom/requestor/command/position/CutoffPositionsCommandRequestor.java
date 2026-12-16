package org.mojave.core.wallet.intercom.requestor.command.position;

import org.mojave.core.wallet.contract.command.position.CutoffPositionsCommand;
import org.mojave.core.wallet.intercom.requestor.WalletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CutoffPositionsCommandRequestor implements CutoffPositionsCommand {

    private final WalletRequest request;

    @Override
    public Output execute(final Input input) {

        return this.request.send(SUBJECT_NAME, input, Output.class);
    }
}
