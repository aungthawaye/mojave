package org.mojave.core.wallet.domain.command.liquidity;

import org.mojave.component.jpa.routing.annotation.Write;
import org.mojave.component.misc.logger.ObjectLogger;
import org.mojave.core.wallet.contract.command.liquidity.AllocateLiquidityCommand;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.contract.exception.InsufficientCashException;
import org.mojave.core.wallet.contract.exception.WalletIdNotFoundException;
import org.mojave.scheme.rule.identifier.wallet.WalletUpdateId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

@Service
@Primary
@Validated
public class AllocateLiquidityCommandHandler implements AllocateLiquidityCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(AllocateLiquidityCommandHandler.class);

    private final LiquidityCommandValidator validator;

    private final WalletOperationEngine walletOperationEngine;

    public AllocateLiquidityCommandHandler(
        final LiquidityCommandValidator validator, final WalletOperationEngine walletOperationEngine) {

        this.validator = validator;
        this.walletOperationEngine = walletOperationEngine;
    }

    @Override
    @Transactional
    @Write
    public Output execute(final Input input) {

        LOGGER.info("AllocateLiquidityCommand : input: ({})", ObjectLogger.log(input));

        final var amount = this.validator.validate(input.walletId(), input.currency(), input.amount());
        final WalletOperationEngine.WalletOperationId operationId;

        try {

            operationId = this.walletOperationEngine.liquidity().allocate(
                input.walletId(), amount,
                input.userData1(), input.userData2(), input.userData3());

        } catch (final WalletOperationEngine.WalletIdNotFoundException exception) {

            final var notFound = new WalletIdNotFoundException(input.walletId());
            notFound.initCause(exception);

            throw notFound;

        } catch (final WalletOperationEngine.InsufficientCashException exception) {

            final var insufficient = new InsufficientCashException(input.walletId());
            insufficient.initCause(exception);

            throw insufficient;
        }

        final var output = new Output(new WalletUpdateId(operationId.id()));

        LOGGER.info("AllocateLiquidityCommand : output : ({})", ObjectLogger.log(output));

        return output;
    }

}
