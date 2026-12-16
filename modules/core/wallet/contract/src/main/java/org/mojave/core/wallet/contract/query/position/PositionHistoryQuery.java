package org.mojave.core.wallet.contract.query.position;

import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.wallet.EngineOperationId;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

public interface PositionHistoryQuery {

    String SUBJECT_NAME = "sub-wallet.position-history-query";

    Output get(Input input);

    record Input(WalletId walletId, int page, int size) {

        public Input {

            Objects.requireNonNull(walletId, "walletId");

            if (page < 0 || size < 1 || size > 500 || (long) page * size > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("Invalid history page or page size.");
            }
        }
    }

    record Entry(EngineOperationId reservationId, WalletId source, WalletId destination,
                 BigDecimal change, Instant actionAt) { }

    record Output(List<Entry> entries, long total) {

        public Output {

            entries = entries == null ? List.of() : List.copyOf(entries);
        }
    }
}
