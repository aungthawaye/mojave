package org.mojave.core.wallet.intercom.replier.command.position;

import org.mojave.core.wallet.contract.command.position.CutoffPositionsCommand;
import org.mojave.core.wallet.intercom.replier.WalletReply;
import org.springframework.stereotype.Component;

@Component
public class CutoffPositionsCommandReplier {

    public CutoffPositionsCommandReplier(final CutoffPositionsCommand handler, final WalletReply reply) {

        reply.subscribe(CutoffPositionsCommand.SUBJECT_NAME, CutoffPositionsCommand.Input.class, handler::execute);
    }
}
