package org.mojave.core.wallet.contract.exception;

import lombok.Getter;
import org.mojave.component.misc.exception.ErrorTemplate;
import org.mojave.component.misc.exception.UncheckedDomainException;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.util.HashMap;
import java.util.Map;

@Getter
public class CashBalanceLimitExceededException extends UncheckedDomainException {

    public static final String CODE = "CASH_BALANCE_LIMIT_EXCEEDED";

    private static final String TEMPLATE =
        "Deposit would exceed the maximum cash balance for walletId ({0}).";

    private final WalletId walletId;

    public CashBalanceLimitExceededException(final WalletId walletId) {

        super(new ErrorTemplate(
            CODE, TEMPLATE, new String[]{walletId.getId().toString()}));

        this.walletId = walletId;
    }

    public static CashBalanceLimitExceededException from(final Map<String, String> extras) {

        final var walletId = new WalletId(Long.parseLong(extras.get(Keys.WALLET_ID)));

        return new CashBalanceLimitExceededException(walletId);
    }

    @Override
    public Map<String, String> extras() {

        final var extras = new HashMap<String, String>();

        extras.put(Keys.WALLET_ID, this.walletId.getId().toString());

        return extras;
    }

    public static final class Keys {

        public static final String WALLET_ID = "walletId";

        private Keys() {
        }

    }

}
