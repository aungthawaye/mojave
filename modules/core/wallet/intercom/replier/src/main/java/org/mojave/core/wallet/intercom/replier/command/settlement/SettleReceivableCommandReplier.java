package org.mojave.core.wallet.intercom.replier.command.settlement;

import org.mojave.core.wallet.contract.command.settlement.SettleReceivableCommand;
import org.mojave.core.wallet.intercom.replier.WalletReply;
import org.springframework.stereotype.Component;

@Component
public class SettleReceivableCommandReplier {

    public SettleReceivableCommandReplier(final SettleReceivableCommand handler, final WalletReply reply) {

        reply.subscribe(SettleReceivableCommand.SUBJECT_NAME, SettleReceivableCommand.Input.class, handler::execute);
    }
}
