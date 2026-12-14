package org.mojave.core.wallet.domain.query.position;

import org.mojave.core.wallet.contract.query.position.PositionHistoryQuery;
import org.mojave.core.wallet.domain.repository.PositionHistoryRepository;
import org.springframework.data.domain.PageRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

@Service
@Primary
@RequiredArgsConstructor
public class PositionHistoryQueryHandler implements PositionHistoryQuery {

    private final PositionHistoryRepository positions;

    @Override
    public Output get(final Input input) {

        final var page = this.positions.findByWalletId(input.walletId(), PageRequest.of(input.page(), input.size()));
        final var entries = page.getContent().stream()
            .map(row -> new Entry(row.getId(), row.getSourceWalletId(), row.getDestinationWalletId(),
                row.changeFor(input.walletId()), row.getActionAt()))
            .toList();

        return new Output(entries, page.getTotalElements());
    }
}
