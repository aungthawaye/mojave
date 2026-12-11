package org.mojave.core.wallet.contract.exception;

import lombok.Getter;
import org.mojave.component.misc.exception.ErrorTemplate;
import org.mojave.component.misc.exception.UncheckedDomainException;
import org.mojave.scheme.rule.enums.wallet.WalletLifecycle;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.util.HashMap;
import java.util.Map;

@Getter
public class NonActiveWalletException extends UncheckedDomainException {

    public static final String CODE = "NON_ACTIVE_WALLET";

    private static final String TEMPLATE =
        "Wallet is not activated : walletId ({0}), lifecycle ({1}).";

    private final WalletId walletId;

    private final WalletLifecycle lifecycle;

    public NonActiveWalletException(final WalletId walletId, final WalletLifecycle lifecycle) {

        super(new ErrorTemplate(
            CODE, TEMPLATE, new String[]{walletId.getId().toString(), lifecycle.name()}));

        this.walletId = walletId;
        this.lifecycle = lifecycle;
    }

    public static NonActiveWalletException from(final Map<String, String> extras) {

        final var walletId = new WalletId(Long.parseLong(extras.get(Keys.WALLET_ID)));
        final var lifecycle = WalletLifecycle.valueOf(extras.get(Keys.LIFECYCLE));

        return new NonActiveWalletException(walletId, lifecycle);
    }

    @Override
    public Map<String, String> extras() {

        final var extras = new HashMap<String, String>();

        extras.put(Keys.WALLET_ID, this.walletId.getId().toString());
        extras.put(Keys.LIFECYCLE, this.lifecycle.name());

        return extras;
    }

    public static final class Keys {

        public static final String WALLET_ID = "walletId";

        public static final String LIFECYCLE = "lifecycle";

        private Keys() {
        }

    }

}
