package org.mojave.core.wallet.intercom.requestor.assertion;

import org.mojave.core.wallet.contract.query.position.PositionHistoryQuery;
import org.mojave.core.wallet.contract.query.position.WalletBalanceQuery;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.wallet.EngineOperationId;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public final class WalletAssertions {

    private static final int PAGE_SIZE = 500;

    private WalletAssertions() {
    }

    public static void assertBalance(final WalletBalanceQuery query, final WalletId wallet,
                                     final BigDecimal cash, final BigDecimal liquidity,
                                     final BigDecimal reserved, final BigDecimal position) {

        final var balance = query.get(new WalletBalanceQuery.Input(wallet, 0));

        assertEquals(wallet, balance.walletId());
        assertAmount(cash, balance.cash(), "Cash", wallet);
        assertAmount(liquidity, balance.liquidity(), "Liquidity", wallet);
        assertAmount(reserved, balance.reserved(), "Reserved", wallet);
        assertAmount(position, balance.position(), "Position", wallet);
        assertAmount(liquidity.subtract(reserved), balance.availableLiquidity(), "Available liquidity", wallet);
    }

    public static void assertHistory(final PositionHistoryQuery query, final WalletId wallet,
                                     final Transfers... routes) {

        final var remaining = new HashMap<EngineOperationId, Transfers>();

        for (final var route : routes) {

            assertTrue(wallet.equals(route.source()) || wallet.equals(route.destination()));

            for (final var id : route.reservations()) {
                assertNull(remaining.put(id, route), () -> "Duplicate reservation " + id);
            }
        }

        final var total = remaining.size();
        var page = 0;

        do {

            final var history = query.get(new PositionHistoryQuery.Input(wallet, page++, PAGE_SIZE));

            assertEquals(total, history.total(), () -> "History count for " + wallet);
            assertEquals(Math.min(PAGE_SIZE, remaining.size()), history.entries().size());

            for (final var entry : history.entries()) {

                final var route = remaining.remove(entry.reservationId());

                assertNotNull(route, () -> "Unexpected or duplicate entry " + entry);
                assertEquals(route.source(), entry.source());
                assertEquals(route.destination(), entry.destination());
                assertNotNull(entry.actionAt());

                final var change = wallet.equals(route.source()) ? route.amount().negate() : route.amount();

                assertAmount(change, entry.change(), "Position change", wallet);
            }
        } while (!remaining.isEmpty());
    }

    private static void assertAmount(final BigDecimal expected, final BigDecimal actual,
                                     final String field, final WalletId wallet) {

        assertEquals(expected.stripTrailingZeros(), actual.stripTrailingZeros(), () -> field + " for " + wallet);
    }

    public record Transfers(WalletId source, WalletId destination, BigDecimal amount,
                            List<EngineOperationId> reservations) {
    }

}
