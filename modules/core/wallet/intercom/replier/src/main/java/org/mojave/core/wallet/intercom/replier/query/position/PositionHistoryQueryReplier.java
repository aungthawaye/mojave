package org.mojave.core.wallet.intercom.replier.query.position;

import org.mojave.core.wallet.contract.query.position.PositionHistoryQuery;
import org.mojave.core.wallet.intercom.replier.WalletReply;
import org.springframework.stereotype.Component;

@Component
public class PositionHistoryQueryReplier {

    public PositionHistoryQueryReplier(final PositionHistoryQuery handler, final WalletReply reply) {

        reply.subscribe(PositionHistoryQuery.SUBJECT_NAME, PositionHistoryQuery.Input.class, handler::get);
    }
}
