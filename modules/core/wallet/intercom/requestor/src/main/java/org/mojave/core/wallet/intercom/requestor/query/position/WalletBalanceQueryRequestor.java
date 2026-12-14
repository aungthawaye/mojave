package org.mojave.core.wallet.intercom.requestor.query.position;

import org.mojave.core.wallet.contract.query.position.WalletBalanceQuery;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletBalance;
import org.mojave.core.wallet.intercom.requestor.WalletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class WalletBalanceQueryRequestor implements WalletBalanceQuery {

    private final WalletRequest request;

    @Override
    public WalletBalance get(final Input input) {

        return this.request.send(SUBJECT_NAME, input, WalletBalance.class);
    }
}
