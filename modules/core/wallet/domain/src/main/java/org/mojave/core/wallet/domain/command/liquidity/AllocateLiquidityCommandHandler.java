package org.mojave.core.wallet.domain.command.liquidity;

import org.mojave.component.jpa.routing.annotation.Write;
import org.mojave.component.misc.logger.ObjectLogger;
import org.mojave.core.wallet.contract.command.liquidity.AllocateLiquidityCommand;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.contract.exception.AmountPrecisionExceededException;
import org.mojave.core.wallet.contract.exception.InsufficientCashException;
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
public class AllocateLiquidityCommandHandler implements AllocateLiquidityCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(AllocateLiquidityCommandHandler.class);

    private final WalletRepository walletRepository;

    private final WalletOperationEngine walletOperationEngine;

    public AllocateLiquidityCommandHandler(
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

        final var allocateAmount = input
                                      .amount()
                                      .setScale(
                                          input.currency().getScale(),
                                          RoundingMode.UNNECESSARY);

        if (allocateAmount.setScale(CurrencyDecimal.SCALE, RoundingMode.UNNECESSARY).precision() >
            CurrencyDecimal.PRECISION) {
            throw new AmountPrecisionExceededException();
        }

        LOGGER.info("AllocateLiquidityCommand : input: ({})", ObjectLogger.log(input));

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

            operationId = this.walletOperationEngine.liquidity().allocate(
                wallet.getId(), allocateAmount,
                input.userData1(), input.userData2(), input.userData3());

        } catch (final WalletOperationEngine.WalletIdNotFoundException exception) {

            final var notFound = new WalletIdNotFoundException(wallet.getId());
            notFound.initCause(exception);

            throw notFound;

        } catch (final WalletOperationEngine.InsufficientCashException exception) {

            final var insufficient = new InsufficientCashException(wallet.getId());
            insufficient.initCause(exception);

            throw insufficient;
        }

        final var output = new Output(new EngineOperationId(operationId.id()));

        LOGGER.info("AllocateLiquidityCommand : output : ({})", ObjectLogger.log(output));

        return output;
    }

}
