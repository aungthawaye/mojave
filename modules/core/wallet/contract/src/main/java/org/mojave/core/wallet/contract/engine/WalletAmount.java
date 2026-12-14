package org.mojave.core.wallet.contract.engine;

import org.mojave.scheme.rule.constant.CurrencyDecimal;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class WalletAmount {

    private WalletAmount() { }

    public static BigDecimal normalize(final BigDecimal amount) {

        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Transfer amount must be positive.");
        }

        final var normalized = amount.stripTrailingZeros();

        if (normalized.scale() > CurrencyDecimal.SCALE ||
            (long) normalized.precision() - normalized.scale() > CurrencyDecimal.PRECISION - CurrencyDecimal.SCALE) {
            throw new IllegalArgumentException("Amount exceeds the supported currency precision or scale.");
        }

        return normalized.setScale(CurrencyDecimal.SCALE, RoundingMode.UNNECESSARY);
    }
}
