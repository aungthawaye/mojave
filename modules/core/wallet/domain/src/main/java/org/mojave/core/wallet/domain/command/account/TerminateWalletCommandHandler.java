package org.mojave.core.wallet.domain.command.account;

import org.mojave.component.jpa.routing.annotation.Write;
import org.mojave.component.misc.logger.ObjectLogger;
import org.mojave.core.wallet.contract.command.account.TerminateWalletCommand;
import org.mojave.core.wallet.contract.exception.WalletIdNotFoundException;
import org.mojave.core.wallet.domain.repository.WalletRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.util.Objects;

@Service
@Primary
@Validated
public class TerminateWalletCommandHandler implements TerminateWalletCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(TerminateWalletCommandHandler.class);

    private final WalletRepository walletRepository;

    public TerminateWalletCommandHandler(final WalletRepository walletRepository) {

        this.walletRepository = Objects.requireNonNull(walletRepository);
    }

    @Override
    @Transactional
    @Write
    public Output execute(final Input input) {

        LOGGER.info("TerminateWalletCommand : input: ({})", ObjectLogger.log(input));

        final var wallet = this.walletRepository
                               .selectForUpdate(input.walletId())
                               .orElseThrow(() -> new WalletIdNotFoundException(input.walletId()));

        wallet.close();

        this.walletRepository.save(wallet);

        final var output = new Output();

        LOGGER.info("TerminateWalletCommand : output : ({})", ObjectLogger.log(output));

        return output;
    }

}
