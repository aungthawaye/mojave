package org.mojave.core.wallet.domain.command.account;

import org.springframework.validation.annotation.Validated;

import org.mojave.component.jpa.routing.annotation.Write;
import org.mojave.component.misc.handy.Snowflake;
import org.mojave.component.misc.logger.ObjectLogger;
import org.mojave.core.wallet.contract.command.account.CreateWalletCommand;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.contract.exception.WalletExistsForCriteriaException;
import org.mojave.core.wallet.domain.model.Wallet;
import org.mojave.core.wallet.domain.repository.WalletRepository;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

@Service
@Primary
@Validated
public class CreateWalletCommandHandler implements CreateWalletCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(CreateWalletCommandHandler.class);

    private final WalletRepository walletRepository;

    private final WalletOperationEngine walletOperationEngine;

    public CreateWalletCommandHandler(final WalletRepository walletRepository,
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

        Objects.requireNonNull(input);
        Objects.requireNonNull(input.walletOwnerId());
        Objects.requireNonNull(input.currency());

        LOGGER.info("CreateWalletCommand : input: ({})", ObjectLogger.log(input));

        final var tag = input.tag() == null ? null : input.tag().trim();
        final var criteria = WalletRepository.Filters.withOwnerId(input.walletOwnerId())
                                 .and(WalletRepository.Filters.withCurrency(input.currency()))
                                 .and(WalletRepository.Filters.withTag(tag));

        if (this.walletRepository.exists(criteria)) {
            throw new WalletExistsForCriteriaException(input.walletOwnerId(), input.currency(), tag);
        }

        final var walletId = new WalletId(Snowflake.get().nextId());
        final var wallet = new Wallet(
            walletId, input.walletOwnerId(), input.currency(), tag, input.name());

        this.walletRepository.saveAndFlush(wallet);

        try {

            this.walletOperationEngine.account().create(
                wallet.getId(), wallet.getTag(), wallet.getName(), null);

        } catch (final WalletOperationEngine.DuplicateWalletIdException exception) {
            throw new IllegalStateException(
                "Generated wallet ID already exists in the wallet engine: " + walletId.getId(),
                exception);
        }

        final var output = new Output(wallet.getId());

        LOGGER.info("CreateWalletCommand : output : ({})", ObjectLogger.log(output));

        return output;
    }

}
