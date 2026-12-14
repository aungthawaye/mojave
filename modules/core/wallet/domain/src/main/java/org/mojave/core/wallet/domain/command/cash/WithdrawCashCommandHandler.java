package org.mojave.core.wallet.domain.command.cash;

import org.mojave.component.jpa.routing.annotation.Write;
import org.mojave.component.misc.handy.Snowflake;
import org.mojave.component.misc.logger.ObjectLogger;
import org.mojave.core.wallet.contract.command.cash.WithdrawCashCommand;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.contract.exception.AmountPrecisionExceededException;
import org.mojave.core.wallet.contract.exception.InsufficientCashException;
import org.mojave.core.wallet.contract.exception.NonActiveWalletException;
import org.mojave.core.wallet.contract.exception.WalletCurrencyMismatchException;
import org.mojave.core.wallet.contract.exception.WalletIdNotFoundException;
import org.mojave.core.wallet.contract.exception.ZeroOrNegativeAmountException;
import org.mojave.core.wallet.domain.model.CashHistory;
import org.mojave.core.wallet.domain.repository.CashHistoryRepository;
import org.mojave.core.wallet.domain.repository.WalletRepository;
import org.mojave.scheme.rule.constant.CurrencyDecimal;
import org.mojave.scheme.rule.enums.wallet.CashAction;
import org.mojave.scheme.rule.enums.wallet.WalletLifecycle;
import org.mojave.scheme.rule.identifier.wallet.CashHistoryId;
import org.mojave.scheme.rule.identifier.wallet.WithdrawId;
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
public class WithdrawCashCommandHandler implements WithdrawCashCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(WithdrawCashCommandHandler.class);

    private final WalletRepository walletRepository;

    private final CashHistoryRepository cashHistoryRepository;

    private final WalletOperationEngine walletOperationEngine;

    public WithdrawCashCommandHandler(final WalletRepository walletRepository,
                                      final CashHistoryRepository cashHistoryRepository,
                                      final WalletOperationEngine walletOperationEngine) {

        Objects.requireNonNull(walletRepository);
        Objects.requireNonNull(cashHistoryRepository);
        Objects.requireNonNull(walletOperationEngine);

        this.walletRepository = walletRepository;
        this.cashHistoryRepository = cashHistoryRepository;
        this.walletOperationEngine = walletOperationEngine;
    }

    @Override
    @Transactional
    @Write
    public Output execute(final Input input) {

        if (input.amount().signum() <= 0) {
            throw new ZeroOrNegativeAmountException();
        }

        final var withdrawAmount = input
                                       .amount()
                                       .setScale(
                                           input.currency().getScale(),
                                           RoundingMode.UNNECESSARY);

        if (withdrawAmount.setScale(CurrencyDecimal.SCALE, RoundingMode.UNNECESSARY).precision() >
            CurrencyDecimal.PRECISION) {
            throw new AmountPrecisionExceededException();
        }

        LOGGER.info("WithdrawCashCommand : input: ({})", ObjectLogger.log(input));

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

        final WalletOperationEngine.CashReceipt receipt;

        try {

            receipt = this.walletOperationEngine
                          .liquidity()
                          .withdraw(
                              wallet.getId(), withdrawAmount, input.userData1(), input.userData2(),
                              input.userData3());

        } catch (final WalletOperationEngine.WalletIdNotFoundException exception) {

            final var notFound = new WalletIdNotFoundException(wallet.getId());
            notFound.initCause(exception);

            throw notFound;

        } catch (final WalletOperationEngine.InsufficientCashException exception) {

            final var insufficientCash = new InsufficientCashException(wallet.getId());
            insufficientCash.initCause(exception);

            throw insufficientCash;
        }

        final var cashHistoryId = new CashHistoryId(Snowflake.get().nextId());
        final var cashHistory = new CashHistory(
            cashHistoryId, wallet.getId(), receipt.walletOperationId(), CashAction.WITHDRAW,
            withdrawAmount, receipt.previousBalance(), receipt.currentBalance(),
            receipt.actionAt());

        this.cashHistoryRepository.save(cashHistory);

        final var output = new Output(new WithdrawId(cashHistoryId.getId()));

        LOGGER.info("WithdrawCashCommand : output : ({})", ObjectLogger.log(output));

        return output;
    }

}
