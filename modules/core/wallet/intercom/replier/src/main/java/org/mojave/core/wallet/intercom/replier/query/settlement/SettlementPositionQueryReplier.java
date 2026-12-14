package org.mojave.core.wallet.intercom.replier.query.settlement;

import org.mojave.core.wallet.contract.query.settlement.SettlementPositionQuery;
import org.mojave.core.wallet.intercom.replier.WalletReply;
import org.springframework.stereotype.Component;

@Component
public class SettlementPositionQueryReplier {

    public SettlementPositionQueryReplier(final SettlementPositionQuery handler, final WalletReply reply) {

        reply.subscribe(SettlementPositionQuery.SUBJECT_NAME, SettlementPositionQuery.Input.class, handler::get);
    }
}
