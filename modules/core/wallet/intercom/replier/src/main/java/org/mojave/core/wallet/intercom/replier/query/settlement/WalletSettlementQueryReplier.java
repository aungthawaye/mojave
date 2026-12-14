package org.mojave.core.wallet.intercom.replier.query.settlement;

import org.mojave.core.wallet.contract.query.settlement.WalletSettlementQuery;
import org.mojave.core.wallet.intercom.replier.WalletReply;
import org.springframework.stereotype.Component;

@Component
public class WalletSettlementQueryReplier {

    public WalletSettlementQueryReplier(final WalletSettlementQuery handler, final WalletReply reply) {

        reply.subscribe(WalletSettlementQuery.SUBJECT_NAME, WalletSettlementQuery.Input.class, handler::get);
    }
}
