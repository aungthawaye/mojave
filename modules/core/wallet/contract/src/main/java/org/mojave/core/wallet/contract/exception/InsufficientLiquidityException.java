package org.mojave.core.wallet.contract.exception;

import lombok.Getter;
import org.mojave.component.misc.exception.ErrorTemplate;
import org.mojave.component.misc.exception.UncheckedDomainException;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.util.HashMap;
import java.util.Map;

@Getter
public class InsufficientLiquidityException extends UncheckedDomainException {

    public static final String CODE = "INSUFFICIENT_LIQUIDITY";

    private static final String TEMPLATE =
        "Insufficient liquidity for walletId ({0}).";

    private final WalletId walletId;

    public InsufficientLiquidityException(final WalletId walletId) {

        super(new ErrorTemplate(
            CODE, TEMPLATE, new String[]{walletId.getId().toString()}));

        this.walletId = walletId;
    }

    public static InsufficientLiquidityException from(final Map<String, String> extras) {

        final var walletId = new WalletId(Long.parseLong(extras.get(Keys.WALLET_ID)));

        return new InsufficientLiquidityException(walletId);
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
