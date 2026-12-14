package org.mojave.core.wallet.intercom.replier.command.settlement;

import org.mojave.core.wallet.contract.command.settlement.CreateSettlementCutoffCommand;
import org.mojave.core.wallet.intercom.replier.WalletReply;
import org.springframework.stereotype.Component;

@Component
public class CreateSettlementCutoffCommandReplier {

    public CreateSettlementCutoffCommandReplier(final CreateSettlementCutoffCommand handler, final WalletReply reply) {

        reply.subscribe(CreateSettlementCutoffCommand.SUBJECT_NAME, CreateSettlementCutoffCommand.Input.class, handler::execute);
    }
}
