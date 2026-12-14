package org.mojave.core.wallet.domain.command.liquidity;

import org.mojave.core.wallet.contract.exception.AmountPrecisionExceededException;
import org.mojave.core.wallet.contract.exception.NonActiveWalletException;
import org.mojave.core.wallet.contract.exception.WalletCurrencyMismatchException;
import org.mojave.core.wallet.contract.exception.WalletIdNotFoundException;
import org.mojave.core.wallet.contract.exception.ZeroOrNegativeAmountException;
import org.mojave.core.wallet.domain.repository.WalletRepository;
import org.mojave.scheme.rule.constant.CurrencyDecimal;
import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.enums.wallet.WalletLifecycle;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Component
public class LiquidityCommandValidator {

    private final WalletRepository walletRepository;

    public LiquidityCommandValidator(final WalletRepository walletRepository) {

        this.walletRepository = walletRepository;
    }

    public BigDecimal validate(final WalletId walletId, final Currency currency,
                               final BigDecimal amount) {

        if (amount.signum() <= 0) {
            throw new ZeroOrNegativeAmountException();
        }

        final BigDecimal normalized;

        try {

            normalized = amount.setScale(currency.getScale(), RoundingMode.UNNECESSARY);

            if (normalized.setScale(CurrencyDecimal.SCALE, RoundingMode.UNNECESSARY).precision() >
                CurrencyDecimal.PRECISION) {
                throw new AmountPrecisionExceededException();
            }

        } catch (final ArithmeticException exception) {

            final var invalidAmount = new AmountPrecisionExceededException();
            invalidAmount.initCause(exception);

            throw invalidAmount;
        }

        final var wallet = this.walletRepository
                               .findOne(WalletRepository.Filters.withId(walletId))
                               .orElseThrow(() -> new WalletIdNotFoundException(walletId));

        if (wallet.getLifecycle() != WalletLifecycle.ACTIVATED) {
            throw new NonActiveWalletException(walletId, wallet.getLifecycle());
        }

        if (wallet.getCurrency() != currency) {
            throw new WalletCurrencyMismatchException(walletId, wallet.getCurrency(), currency);
        }

        return normalized;
    }

}
