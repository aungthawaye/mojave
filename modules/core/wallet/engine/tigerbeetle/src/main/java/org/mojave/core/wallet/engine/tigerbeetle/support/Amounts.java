package org.mojave.core.wallet.engine.tigerbeetle.support;

import org.mojave.core.wallet.contract.engine.WalletAmount;
import org.mojave.scheme.rule.constant.CurrencyDecimal;

import java.math.BigDecimal;
import java.math.BigInteger;

public final class Amounts {

    private Amounts() { }

    public static BigInteger toUnits(final BigDecimal amount) {

        return WalletAmount.normalize(amount).unscaledValue();
    }

    public static BigDecimal fromUnits(final BigInteger units) {

        return new BigDecimal(units, CurrencyDecimal.SCALE);
    }
}
