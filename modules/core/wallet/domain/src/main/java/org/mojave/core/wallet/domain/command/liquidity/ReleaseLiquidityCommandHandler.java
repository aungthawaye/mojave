package org.mojave.core.wallet.domain.command.liquidity;

import org.mojave.component.jpa.routing.annotation.Write;
import org.mojave.component.misc.logger.ObjectLogger;
import org.mojave.core.wallet.contract.command.liquidity.ReleaseLiquidityCommand;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.contract.exception.CashBalanceLimitExceededException;
import org.mojave.core.wallet.contract.exception.InsufficientLiquidityException;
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
public class ReleaseLiquidityCommandHandler implements ReleaseLiquidityCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReleaseLiquidityCommandHandler.class);

    private final LiquidityCommandValidator validator;

    private final WalletOperationEngine walletOperationEngine;

    public ReleaseLiquidityCommandHandler(
        final LiquidityCommandValidator validator, final WalletOperationEngine walletOperationEngine) {

        this.validator = validator;
        this.walletOperationEngine = walletOperationEngine;
    }

    @Override
    @Transactional
    @Write
    public Output execute(final Input input) {

        LOGGER.info("ReleaseLiquidityCommand : input: ({})", ObjectLogger.log(input));

        final var amount = this.validator.validate(input.walletId(), input.currency(), input.amount());
        final WalletOperationEngine.WalletOperationId operationId;

        try {

            operationId = this.walletOperationEngine.liquidity().release(
                input.walletId(), amount);

        } catch (final WalletOperationEngine.WalletIdNotFoundException exception) {

            final var notFound = new WalletIdNotFoundException(input.walletId());
            notFound.initCause(exception);

            throw notFound;

        } catch (final WalletOperationEngine.InsufficientLiquidityException exception) {

            final var insufficient = new InsufficientLiquidityException(input.walletId());
            insufficient.initCause(exception);

            throw insufficient;

        } catch (final WalletOperationEngine.CashBalanceLimitExceededException exception) {

            final var limitExceeded = new CashBalanceLimitExceededException(input.walletId());
            limitExceeded.initCause(exception);

            throw limitExceeded;
        }

        final var output = new Output(new WalletUpdateId(operationId.id()));

        LOGGER.info("ReleaseLiquidityCommand : output : ({})", ObjectLogger.log(output));

        return output;
    }

}
