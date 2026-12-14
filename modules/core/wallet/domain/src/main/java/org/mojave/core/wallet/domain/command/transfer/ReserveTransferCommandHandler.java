package org.mojave.core.wallet.domain.command.transfer;

import org.mojave.component.jpa.routing.annotation.Write;
import org.mojave.component.misc.logger.ObjectLogger;
import org.mojave.core.wallet.contract.command.transfer.ReserveTransferCommand;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.contract.exception.AmountPrecisionExceededException;
import org.mojave.core.wallet.contract.exception.InsufficientLiquidityException;
import org.mojave.core.wallet.contract.exception.NonActiveWalletException;
import org.mojave.core.wallet.contract.exception.WalletCurrencyMismatchException;
import org.mojave.core.wallet.contract.exception.WalletIdNotFoundException;
import org.mojave.core.wallet.contract.exception.ZeroOrNegativeAmountException;
import org.mojave.core.wallet.domain.repository.WalletRepository;
import org.mojave.scheme.rule.constant.CurrencyDecimal;
import org.mojave.scheme.rule.enums.wallet.WalletLifecycle;
import org.mojave.scheme.rule.identifier.wallet.WalletUpdateId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.RoundingMode;
import java.util.Objects;

@Service
@Primary
@Validated
public class ReserveTransferCommandHandler implements ReserveTransferCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReserveTransferCommandHandler.class);

    private final WalletRepository walletRepository;

    private final WalletOperationEngine walletOperationEngine;

    public ReserveTransferCommandHandler(final WalletRepository walletRepository,
                                      final WalletOperationEngine walletOperationEngine) {

        Objects.requireNonNull(walletRepository);
        Objects.requireNonNull(walletOperationEngine);

        this.walletRepository = walletRepository;
        this.walletOperationEngine = walletOperationEngine;
    }

    @Override
    @Transactional
    @Write
    public Output execute(final Input input) {

        if (input.amount().signum() <= 0) {
            throw new ZeroOrNegativeAmountException();
        }

        final var amount = input
                                       .amount()
                                       .setScale(
                                           input.currency().getScale(),
                                           RoundingMode.UNNECESSARY);

        if (amount.setScale(CurrencyDecimal.SCALE, RoundingMode.UNNECESSARY).precision() >
            CurrencyDecimal.PRECISION) {
            throw new AmountPrecisionExceededException();
        }

        LOGGER.info("ReserveTransferCommand : input: ({})", ObjectLogger.log(input));

        if (input.sourceWalletId().equals(input.destinationWalletId())) {
            throw new IllegalArgumentException("Transfer wallets must be different.");
        }

        this.validateWallet(input.sourceWalletId(), input.currency());
        this.validateWallet(input.destinationWalletId(), input.currency());

        final WalletOperationEngine.WalletOperationId reservationId;

        try {

            reservationId = this.walletOperationEngine.liquidity().reserve(
                input.sourceWalletId(), input.destinationWalletId(), amount,
                input.userData1(), input.userData2(), input.userData3());

        } catch (final WalletOperationEngine.WalletIdNotFoundException exception) {
            throw new IllegalStateException(exception.getMessage(), exception);

        } catch (final WalletOperationEngine.InsufficientLiquidityException exception) {

            final var insufficientLiquidity = new InsufficientLiquidityException(input.sourceWalletId());
            insufficientLiquidity.initCause(exception);

            throw insufficientLiquidity;
        }

        final var output = new Output(new WalletUpdateId(reservationId.id()));

        LOGGER.info("ReserveTransferCommand : output : ({})", ObjectLogger.log(output));

        return output;
    }

    private void validateWallet(final WalletId walletId, final Currency currency) {

        final var wallet = this.walletRepository
                               .findOne(WalletRepository.Filters.withId(walletId))
                               .orElseThrow(() -> new WalletIdNotFoundException(walletId));

        if (wallet.getLifecycle() != WalletLifecycle.ACTIVATED) {
            throw new NonActiveWalletException(wallet.getId(), wallet.getLifecycle());
        }

        if (wallet.getCurrency() != currency) {
            throw new WalletCurrencyMismatchException(
                wallet.getId(), wallet.getCurrency(), currency);
        }
    }

}
