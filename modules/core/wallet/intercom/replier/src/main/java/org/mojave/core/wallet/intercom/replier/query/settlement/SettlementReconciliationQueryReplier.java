package org.mojave.core.wallet.intercom.replier.query.settlement;

import org.mojave.core.wallet.contract.query.settlement.SettlementReconciliationQuery;
import org.mojave.core.wallet.intercom.replier.WalletReply;
import org.springframework.stereotype.Component;

@Component
public class SettlementReconciliationQueryReplier {

    public SettlementReconciliationQueryReplier(final SettlementReconciliationQuery handler, final WalletReply reply) {

        reply.subscribe(SettlementReconciliationQuery.SUBJECT_NAME, SettlementReconciliationQuery.Input.class, handler::get);
    }
}
