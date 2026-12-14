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
import org.mojave.core.wallet.contract.query.account.WalletQuery;
import org.mojave.core.wallet.intercom.requestor.WalletIntercomRequestorTestConfiguration;
import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.enums.wallet.WalletLifecycle;
import org.mojave.scheme.rule.identifier.wallet.WalletOwnerId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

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

        final var deposit = this.depositCashCommand.execute(
            new DepositCashCommand.Input(payer.walletId(), Currency.USD, amount, null, null, null));

        final var allocation = this.allocateLiquidityCommand.execute(
            new AllocateLiquidityCommand.Input(
                payer.walletId(), Currency.USD, amount, null, null, null));

        assertNotNull(deposit.depositId());
        assertNotNull(allocation.walletUpdateId());

        final var reservation = this.reserveTransferCommand.execute(
            new ReserveTransferCommand.Input(
                payer.walletId(), payee.walletId(), Currency.USD, amount, null, null, null));

        assertNotNull(reservation.walletUpdateId());

        final var commit = this.commitTransferCommand.execute(
            new CommitTransferCommand.Input(reservation.walletUpdateId()));

        assertEquals(reservation.walletUpdateId(), commit.walletUpdateId());

        final var release = this.releaseLiquidityCommand.execute(
            new ReleaseLiquidityCommand.Input(payee.walletId(), Currency.USD, amount));

        final var withdrawal = this.withdrawCashCommand.execute(
            new WithdrawCashCommand.Input(payee.walletId(), Currency.USD, amount, null, null, null));

        assertNotNull(release.walletUpdateId());
        assertNotNull(withdrawal.withdrawId());
    }

}
