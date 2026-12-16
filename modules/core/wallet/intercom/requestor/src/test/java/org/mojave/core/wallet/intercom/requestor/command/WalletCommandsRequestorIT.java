package org.mojave.core.wallet.intercom.requestor.command;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mojave.core.wallet.contract.command.account.ActivateWalletCommand;
import org.mojave.core.wallet.contract.command.liquidity.AllocateLiquidityCommand;
import org.mojave.core.wallet.contract.command.transfer.CommitTransferCommand;
import org.mojave.core.wallet.contract.command.account.CreateWalletCommand;
import org.mojave.core.wallet.contract.command.account.DeactivateWalletCommand;
import org.mojave.core.wallet.contract.command.cash.DepositCashCommand;
import org.mojave.core.wallet.contract.command.liquidity.ReleaseLiquidityCommand;
import org.mojave.core.wallet.contract.command.transfer.ReserveTransferCommand;
import org.mojave.core.wallet.contract.command.account.SuspendWalletCommand;
import org.mojave.core.wallet.contract.command.account.TerminateWalletCommand;
import org.mojave.core.wallet.contract.command.cash.WithdrawCashCommand;
import org.mojave.core.wallet.contract.exception.InsufficientLiquidityException;
import org.mojave.core.wallet.contract.exception.NonActiveWalletException;
import org.mojave.core.wallet.contract.query.account.WalletQuery;
import org.mojave.core.wallet.contract.query.position.PositionHistoryQuery;
import org.mojave.core.wallet.contract.query.position.WalletBalanceQuery;
import org.mojave.core.wallet.intercom.requestor.assertion.WalletAssertions.Transfers;
import org.mojave.core.wallet.intercom.requestor.WalletIntercomRequestorTestConfiguration;
import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.enums.wallet.WalletLifecycle;
import org.mojave.scheme.rule.identifier.wallet.WalletOwnerId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static java.math.BigDecimal.ZERO;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mojave.core.wallet.intercom.requestor.assertion.WalletAssertions.assertBalance;
import static org.mojave.core.wallet.intercom.requestor.assertion.WalletAssertions.assertHistory;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@ExtendWith(SpringExtension.class)
@ContextConfiguration(
    classes = {
        WalletIntercomRequestorTestConfiguration.class})
@DisplayName("Wallet Commands Requestor Integration Test")
public class WalletCommandsRequestorIT {

    @Autowired
    private ActivateWalletCommand activateWalletCommand;

    @Autowired
    private AllocateLiquidityCommand allocateLiquidityCommand;

    @Autowired
    private CommitTransferCommand commitTransferCommand;

    @Autowired
    private CreateWalletCommand createWalletCommand;

    @Autowired
    private DeactivateWalletCommand deactivateWalletCommand;

    @Autowired
    private DepositCashCommand depositCashCommand;

    @Autowired
    private ReleaseLiquidityCommand releaseLiquidityCommand;

    @Autowired
    private ReserveTransferCommand reserveTransferCommand;

    @Autowired
    private SuspendWalletCommand suspendWalletCommand;

    @Autowired
    private TerminateWalletCommand terminateWalletCommand;

    @Autowired
    private WithdrawCashCommand withdrawCashCommand;

    @Autowired
    private WalletQuery walletQuery;

    @Autowired
    private WalletBalanceQuery walletBalanceQuery;

    @Autowired
    private PositionHistoryQuery positionHistoryQuery;

    @Test
    @DisplayName("Execute wallet lifecycle commands through requestor")
    public void lifecycle() {

        final var created = this.createWalletCommand.execute(
            new CreateWalletCommand.Input(
                new WalletOwnerId(700_001L), Currency.USD, "Requestor Wallet",
                "lifecycle-" + UUID.randomUUID()));

        final var walletId = created.walletId();

        assertNotNull(walletId);
        assertEquals(WalletLifecycle.ACTIVATED, this.walletQuery.get(walletId).lifecycle());

        this.suspendWalletCommand.execute(new SuspendWalletCommand.Input(walletId));

        assertEquals(WalletLifecycle.SUSPENDED, this.walletQuery.get(walletId).lifecycle());

        this.activateWalletCommand.execute(new ActivateWalletCommand.Input(walletId));

        assertEquals(WalletLifecycle.ACTIVATED, this.walletQuery.get(walletId).lifecycle());

        this.deactivateWalletCommand.execute(new DeactivateWalletCommand.Input(walletId));

        assertEquals(WalletLifecycle.DEACTIVATED, this.walletQuery.get(walletId).lifecycle());

        this.terminateWalletCommand.execute(new TerminateWalletCommand.Input(walletId));

        assertEquals(WalletLifecycle.CLOSED, this.walletQuery.get(walletId).lifecycle());
    }

    @Test
    @DisplayName("Reject a suspended destination before reserving liquidity")
    public void suspendedDestination() {

        final var suffix = UUID.randomUUID().toString();
        final var payer = this.createWalletCommand.execute(
            new CreateWalletCommand.Input(
                new WalletOwnerId(700_004L), Currency.USD, "Active", "active-" + suffix));
        final var payee = this.createWalletCommand.execute(
            new CreateWalletCommand.Input(
                new WalletOwnerId(700_005L), Currency.USD, "Suspended", "suspended-" + suffix));

        this.suspendWalletCommand.execute(new SuspendWalletCommand.Input(payee.walletId()));

        final var input = new ReserveTransferCommand.Input(
            payer.walletId(), payee.walletId(), Currency.USD, BigDecimal.ONE, null, null, null);

        final var rejection = assertThrows(
            NonActiveWalletException.class, () -> this.reserveTransferCommand.execute(input));

        assertEquals(payee.walletId(), rejection.getWalletId());
        assertEquals(WalletLifecycle.SUSPENDED, rejection.getLifecycle());
        assertBalance(this.walletBalanceQuery, payer.walletId(), ZERO, ZERO, ZERO, ZERO);
    }

    @Test
    @DisplayName("Reject an unfunded reservation without changing balances or history")
    public void insufficientLiquidity() {

        final var suffix = UUID.randomUUID().toString();
        final var payer = this.createWalletCommand.execute(
            new CreateWalletCommand.Input(
                new WalletOwnerId(700_006L), Currency.USD, "Unfunded", "unfunded-" + suffix));
        final var payee = this.createWalletCommand.execute(
            new CreateWalletCommand.Input(
                new WalletOwnerId(700_007L), Currency.USD, "Recipient", "recipient-" + suffix));

        final var input = new ReserveTransferCommand.Input(
            payer.walletId(), payee.walletId(), Currency.USD, BigDecimal.ONE, null, null, null);

        final var rejection = assertThrows(
            InsufficientLiquidityException.class, () -> this.reserveTransferCommand.execute(input));

        assertEquals(payer.walletId(), rejection.getWalletId());
        assertBalance(this.walletBalanceQuery, payer.walletId(), ZERO, ZERO, ZERO, ZERO);
        assertHistory(this.positionHistoryQuery, payer.walletId());
        assertHistory(this.positionHistoryQuery, payee.walletId());
    }

    @Test
    @DisplayName("Transfer allocated liquidity and withdraw the received cash through requestor")
    public void successful() {

        final var suffix = UUID.randomUUID().toString();
        final var amount = new BigDecimal("125.50");

        final var payer = this.createWalletCommand.execute(
            new CreateWalletCommand.Input(
                new WalletOwnerId(700_002L), Currency.USD, "Requestor Payer", "payer-" + suffix));

        final var payee = this.createWalletCommand.execute(
            new CreateWalletCommand.Input(
                new WalletOwnerId(700_003L), Currency.USD, "Requestor Payee", "payee-" + suffix));

        assertNotNull(payer.walletId());
        assertNotNull(payee.walletId());
        assertNotEquals(payer.walletId(), payee.walletId());
        assertBalance(this.walletBalanceQuery, payer.walletId(), ZERO, ZERO, ZERO, ZERO);
        assertBalance(this.walletBalanceQuery, payee.walletId(), ZERO, ZERO, ZERO, ZERO);

        final var deposit = this.depositCashCommand.execute(
            new DepositCashCommand.Input(payer.walletId(), Currency.USD, amount, null, null, null));

        assertNotNull(deposit.depositId());
        assertBalance(this.walletBalanceQuery, payer.walletId(), amount, ZERO, ZERO, ZERO);

        final var allocation = this.allocateLiquidityCommand.execute(
            new AllocateLiquidityCommand.Input(
                payer.walletId(), Currency.USD, amount, null, null, null));

        assertNotNull(allocation.engineOperationId());
        assertBalance(this.walletBalanceQuery, payer.walletId(), ZERO, amount, ZERO, ZERO);

        final var reservation = this.reserveTransferCommand.execute(
            new ReserveTransferCommand.Input(
                payer.walletId(), payee.walletId(), Currency.USD, amount, null, null, null));

        assertNotNull(reservation.engineOperationId());
        assertBalance(this.walletBalanceQuery, payer.walletId(), ZERO, amount, amount, ZERO);
        assertBalance(this.walletBalanceQuery, payee.walletId(), ZERO, ZERO, ZERO, ZERO);

        assertHistory(this.positionHistoryQuery, payer.walletId());
        assertHistory(this.positionHistoryQuery, payee.walletId());

        final var commit = this.commitTransferCommand.execute(
            new CommitTransferCommand.Input(reservation.engineOperationId()));

        assertEquals(reservation.engineOperationId(), commit.engineOperationId());
        assertBalance(this.walletBalanceQuery, payer.walletId(), ZERO, ZERO, ZERO, amount.negate());
        assertBalance(this.walletBalanceQuery, payee.walletId(), ZERO, amount, ZERO, amount);

        final var transfer = new Transfers(
            payer.walletId(), payee.walletId(), amount, List.of(reservation.engineOperationId()));

        assertHistory(this.positionHistoryQuery, payer.walletId(), transfer);
        assertHistory(this.positionHistoryQuery, payee.walletId(), transfer);

        final var release = this.releaseLiquidityCommand.execute(
            new ReleaseLiquidityCommand.Input(payee.walletId(), Currency.USD, amount));

        assertNotNull(release.engineOperationId());
        assertBalance(this.walletBalanceQuery, payee.walletId(), amount, ZERO, ZERO, amount);

        final var withdrawal = this.withdrawCashCommand.execute(
            new WithdrawCashCommand.Input(payee.walletId(), Currency.USD, amount, null, null, null));

        assertNotNull(withdrawal.withdrawId());
        assertBalance(this.walletBalanceQuery, payee.walletId(), ZERO, ZERO, ZERO, amount);
    }

}
