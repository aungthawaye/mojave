package org.mojave.core.wallet.domain.command.transfer;

import org.mojave.component.misc.logger.ObjectLogger;
import org.mojave.core.wallet.contract.command.transfer.ReserveTransferCommand;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.contract.exception.AmountPrecisionExceededException;
import org.mojave.core.wallet.contract.exception.InsufficientLiquidityException;
import org.mojave.core.wallet.contract.exception.ZeroOrNegativeAmountException;
import org.mojave.scheme.rule.constant.CurrencyDecimal;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.ReservedTransfer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;


import java.math.RoundingMode;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Primary
@Validated
public class ReserveTransferCommandHandler implements ReserveTransferCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReserveTransferCommandHandler.class);

    private final WalletOperationEngine walletOperationEngine;

    private final TransferReservationWriter reservations;

    @Override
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

        final var liquidity = this.walletOperationEngine.liquidity();
        final var transfer = new ReservedTransfer(
            liquidity.newReservationId(), input.sourceWalletId(), input.destinationWalletId(), amount);

        // Persist the ID before placing a hold. An unknown engine outcome stays recoverable by ID.
        final var reservation = this.reservations.request(transfer, input.currency());

        try {

            liquidity.reserve(transfer, input.userData1(), input.userData2(), input.userData3());

        } catch (final WalletOperationEngine.WalletIdNotFoundException exception) {

            reservation.reject();
            this.reservations.resolve(reservation);

            throw new IllegalStateException(exception.getMessage(), exception);

        } catch (final WalletOperationEngine.InsufficientLiquidityException exception) {

            reservation.reject();
            this.reservations.resolve(reservation);

            final var insufficientLiquidity = new InsufficientLiquidityException(input.sourceWalletId());
            insufficientLiquidity.initCause(exception);

            throw insufficientLiquidity;
        }

        reservation.confirm();
        this.reservations.resolve(reservation);

        final var output = new Output(reservation.getId().toEngineOperationId());

        LOGGER.info("ReserveTransferCommand : output : ({})", ObjectLogger.log(output));

        return output;
    }

}
