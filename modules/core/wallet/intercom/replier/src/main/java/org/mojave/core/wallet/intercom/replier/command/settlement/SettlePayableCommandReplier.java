package org.mojave.core.wallet.intercom.replier.command.settlement;

import org.mojave.core.wallet.contract.command.settlement.SettlePayableCommand;
import org.mojave.core.wallet.intercom.replier.WalletReply;
import org.springframework.stereotype.Component;

@Component
public class SettlePayableCommandReplier {

    public SettlePayableCommandReplier(final SettlePayableCommand handler, final WalletReply reply) {

        reply.subscribe(SettlePayableCommand.SUBJECT_NAME, SettlePayableCommand.Input.class, handler::execute);
    }
}
