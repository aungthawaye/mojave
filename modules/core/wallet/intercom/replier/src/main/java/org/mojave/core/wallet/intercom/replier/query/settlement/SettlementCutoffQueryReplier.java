package org.mojave.core.wallet.intercom.replier.query.settlement;

import org.mojave.core.wallet.contract.query.settlement.SettlementCutoffQuery;
import org.mojave.core.wallet.intercom.replier.WalletReply;
import org.springframework.stereotype.Component;

@Component
public class SettlementCutoffQueryReplier {

    public SettlementCutoffQueryReplier(final SettlementCutoffQuery handler, final WalletReply reply) {

        reply.subscribe(SettlementCutoffQuery.SUBJECT_NAME, SettlementCutoffQuery.Input.class, handler::get);
    }
}
