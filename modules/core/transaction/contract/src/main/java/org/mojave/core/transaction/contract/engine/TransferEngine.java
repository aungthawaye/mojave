package org.mojave.core.transaction.contract.engine;

import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.wallet.WalletOwnerId;
import org.mojave.core.wallet.contract.identifier.CommandId;
import org.mojave.core.wallet.contract.identifier.ReservationId;
import org.mojave.core.wallet.contract.identifier.TransferId;
import org.mojave.scheme.rule.identifier.transaction.TransactionId;
import org.mojave.scheme.rule.enums.Currency;
import java.time.Instant;
import org.mojave.scheme.rule.scenario.ScenarioType;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;

public interface TransferEngine<P> {

    TransferId abort(CommandId commandId, ReservationId reservationId, String reason);

    TransferId commit(CommandId commandId, ReservationId reservationId);

    Definition getDefinition();

    ScenarioType getScenario();

    ReservationId reserve(CommandId commandId, TransactionId transactionId, Instant transactionAt,
                          P request, ReservationParameterResolver<P> resolver);

    interface ReservationParameterResolver<P> {

        String description(P parameter);

        WalletId destinationWalletId(P parameter);

        Map<String, BigDecimal> otherAmounts(P parameter);

        WalletId sourceWalletId(P parameter);

        Currency currency(P parameter);

        BigDecimal transferAmount(P parameter);

    }

    record Parameters(Map<String, WalletOwnerId> wallets, Map<String, BigDecimal> amounts) { }

    record Definition(String scenario, Set<String> participants, Set<String> amounts) { }

}
