package org.mojave.core.wallet.contract.exception;

import lombok.Getter;
import org.mojave.component.misc.exception.ErrorTemplate;
import org.mojave.component.misc.exception.UncheckedDomainException;
import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.identifier.wallet.WalletOwnerId;

import java.util.HashMap;
import java.util.Map;

@Getter
public class WalletExistsForCriteriaException extends UncheckedDomainException {

    public static final String CODE = "WALLET_EXISTS_FOR_CRITERIA";

    private static final String TEMPLATE =
        "Wallet already exists for criteria : walletOwnerId ({0}), currency ({1}), tag ({2}).";

    private final WalletOwnerId walletOwnerId;

    private final Currency currency;

    private final String tag;

    public WalletExistsForCriteriaException(final WalletOwnerId walletOwnerId,
                                              final Currency currency, final String tag) {

        super(new ErrorTemplate(
            CODE, TEMPLATE, new String[]{
            walletOwnerId.getId().toString(), currency.name(), tag}));

        this.walletOwnerId = walletOwnerId;
        this.currency = currency;
        this.tag = tag;
    }

    public static WalletExistsForCriteriaException from(final Map<String, String> extras) {

        final var walletOwnerId = new WalletOwnerId(Long.parseLong(extras.get(Keys.WALLET_OWNER_ID)));
        final var currency = Currency.valueOf(extras.get(Keys.CURRENCY));
        final var tag = extras.get(Keys.TAG);

        return new WalletExistsForCriteriaException(walletOwnerId, currency, tag);
    }

    @Override
    public Map<String, String> extras() {

        final var extras = new HashMap<String, String>();

        extras.put(Keys.WALLET_OWNER_ID, this.walletOwnerId.getId().toString());
        extras.put(Keys.CURRENCY, this.currency.name());
        extras.put(Keys.TAG, this.tag);

        return extras;
    }

    public static final class Keys {

        public static final String WALLET_OWNER_ID = "walletOwnerId";

        public static final String CURRENCY = "currency";

        public static final String TAG = "tag";

        private Keys() {
        }

    }

}
