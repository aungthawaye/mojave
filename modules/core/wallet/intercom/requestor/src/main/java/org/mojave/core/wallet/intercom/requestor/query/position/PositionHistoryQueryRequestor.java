package org.mojave.core.wallet.intercom.requestor.query.position;

import org.mojave.core.wallet.contract.query.position.PositionHistoryQuery;
import org.mojave.core.wallet.intercom.requestor.WalletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PositionHistoryQueryRequestor implements PositionHistoryQuery {

    private final WalletRequest request;

    @Override
    public Output get(final Input input) {

        return this.request.send(SUBJECT_NAME, input, Output.class);
    }
}
