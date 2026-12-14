package org.mojave.core.wallet.domain.command.transfer;

import org.mojave.component.misc.logger.ObjectLogger;
import org.mojave.core.wallet.contract.command.transfer.CommitTransferCommand;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.contract.exception.InvalidReservationException;
import org.mojave.core.wallet.domain.component.WalletHistoryRecovery;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;

import java.math.BigInteger;
import java.util.Objects;

@Service
@Primary
@Validated
public class CommitTransferCommandHandler implements CommitTransferCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(CommitTransferCommandHandler.class);

    private final WalletHistoryRecovery recovery;

    public CommitTransferCommandHandler(final WalletHistoryRecovery recovery) {

        this.recovery = Objects.requireNonNull(recovery);
    }

    @Override
    public Output execute(final Input input) {

        LOGGER.info("CommitTransferCommand : input: ({})", ObjectLogger.log(input));

        this.recovery.commit(input.walletUpdateId());

        final var output = new Output(input.walletUpdateId());

        LOGGER.info("CommitTransferCommand : output : ({})", ObjectLogger.log(output));

        return output;
    }

}
