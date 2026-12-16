package org.mojave.core.wallet.domain.command.liquidity;

import org.mojave.component.jpa.routing.annotation.Write;
import org.mojave.component.misc.logger.ObjectLogger;
import org.mojave.core.wallet.contract.command.liquidity.ReleaseLiquidityCommand;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.contract.exception.AmountPrecisionExceededException;
import org.mojave.core.wallet.contract.exception.CashBalanceLimitExceededException;
import org.mojave.core.wallet.contract.exception.InsufficientLiquidityException;
import org.mojave.core.wallet.contract.exception.NonActiveWalletException;
import org.mojave.core.wallet.contract.exception.WalletCurrencyMismatchException;
import org.mojave.core.wallet.contract.exception.WalletIdNotFoundException;
import org.mojave.core.wallet.contract.exception.ZeroOrNegativeAmountException;
import org.mojave.core.wallet.domain.repository.WalletRepository;
import org.mojave.scheme.rule.constant.CurrencyDecimal;
import org.mojave.scheme.rule.enums.wallet.WalletLifecycle;
import org.mojave.scheme.rule.identifier.wallet.EngineOperationId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.math.RoundingMode;
import java.util.Objects;

@Service
@Primary
@Validated
public class ReleaseLiquidityCommandHandler implements ReleaseLiquidityCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReleaseLiquidityCommandHandler.class);

    private final WalletRepository walletRepository;

    private final WalletOperationEngine walletOperationEngine;

    public ReleaseLiquidityCommandHandler(
        final WalletRepository walletRepository, final WalletOperationEngine walletOperationEngine) {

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

        final var releaseAmount = input
                                       .amount()
                                       .setScale(
                                           input.currency().getScale(),
                                           RoundingMode.UNNECESSARY);

        if (releaseAmount.setScale(CurrencyDecimal.SCALE, RoundingMode.UNNECESSARY).precision() >
            CurrencyDecimal.PRECISION) {
            throw new AmountPrecisionExceededException();
        }

        LOGGER.info("ReleaseLiquidityCommand : input: ({})", ObjectLogger.log(input));

        final var wallet = this.walletRepository
                               .findOne(WalletRepository.Filters.withId(input.walletId()))
                               .orElseThrow(() -> new WalletIdNotFoundException(input.walletId()));

        if (wallet.getLifecycle() != WalletLifecycle.ACTIVATED) {
            throw new NonActiveWalletException(wallet.getId(), wallet.getLifecycle());
        }

        if (wallet.getCurrency() != input.currency()) {
            throw new WalletCurrencyMismatchException(
                wallet.getId(), wallet.getCurrency(), input.currency());
        }

        final WalletOperationEngine.WalletOperationId operationId;

        try {

            operationId = this.walletOperationEngine.liquidity().release(
                wallet.getId(), releaseAmount);

        } catch (final WalletOperationEngine.WalletIdNotFoundException exception) {

            final var notFound = new WalletIdNotFoundException(wallet.getId());
            notFound.initCause(exception);

            throw notFound;

        } catch (final WalletOperationEngine.InsufficientLiquidityException exception) {

            final var insufficient = new InsufficientLiquidityException(wallet.getId());
            insufficient.initCause(exception);

            throw insufficient;

        } catch (final WalletOperationEngine.CashBalanceLimitExceededException exception) {

            final var limitExceeded = new CashBalanceLimitExceededException(wallet.getId());
            limitExceeded.initCause(exception);

            throw limitExceeded;
        }

        final var output = new Output(new EngineOperationId(operationId.id()));

        LOGGER.info("ReleaseLiquidityCommand : output : ({})", ObjectLogger.log(output));

        return output;
    }

}
