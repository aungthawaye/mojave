package org.mojave.core.wallet.intercom.replier.query.position;

import org.mojave.core.wallet.contract.query.position.WalletBalanceQuery;
import org.mojave.core.wallet.intercom.replier.WalletReply;
import org.springframework.stereotype.Component;

@Component
public class WalletBalanceQueryReplier {

    public WalletBalanceQueryReplier(final WalletBalanceQuery handler, final WalletReply reply) {

        reply.subscribe(WalletBalanceQuery.SUBJECT_NAME, WalletBalanceQuery.Input.class, handler::get);
    }
}
