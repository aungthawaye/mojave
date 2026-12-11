package org.mojave.core.wallet.contract.exception;

import lombok.Getter;
import org.mojave.component.misc.exception.ErrorTemplate;
import org.mojave.component.misc.exception.UncheckedDomainException;
import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.util.HashMap;
import java.util.Map;

@Getter
public class WalletCurrencyMismatchException extends UncheckedDomainException {

    public static final String CODE = "WALLET_CURRENCY_MISMATCH";

    private static final String TEMPLATE =
        "Wallet currency does not match : walletId ({0}), walletCurrency ({1}), requestedCurrency ({2}).";

    private final WalletId walletId;

    private final Currency walletCurrency;

    private final Currency requestedCurrency;

    public WalletCurrencyMismatchException(final WalletId walletId, final Currency walletCurrency,
                                           final Currency requestedCurrency) {

        super(new ErrorTemplate(
            CODE, TEMPLATE, new String[]{
            walletId.getId().toString(), walletCurrency.name(), requestedCurrency.name()}));

        this.walletId = walletId;
        this.walletCurrency = walletCurrency;
        this.requestedCurrency = requestedCurrency;
    }

    public static WalletCurrencyMismatchException from(final Map<String, String> extras) {

        final var walletId = new WalletId(Long.parseLong(extras.get(Keys.WALLET_ID)));
        final var walletCurrency = Currency.valueOf(extras.get(Keys.WALLET_CURRENCY));
        final var requestedCurrency = Currency.valueOf(extras.get(Keys.REQUESTED_CURRENCY));

        return new WalletCurrencyMismatchException(walletId, walletCurrency, requestedCurrency);
    }

    @Override
    public Map<String, String> extras() {

        final var extras = new HashMap<String, String>();

        extras.put(Keys.WALLET_ID, this.walletId.getId().toString());
        extras.put(Keys.WALLET_CURRENCY, this.walletCurrency.name());
        extras.put(Keys.REQUESTED_CURRENCY, this.requestedCurrency.name());

        return extras;
    }

    public static final class Keys {

        public static final String WALLET_ID = "walletId";

        public static final String WALLET_CURRENCY = "walletCurrency";

        public static final String REQUESTED_CURRENCY = "requestedCurrency";

        private Keys() {
        }

    }

}
