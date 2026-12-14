package org.mojave.mono.core.admin.api.command.wallet;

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
import org.mojave.component.web.spring.mvc.BaseApiController;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;

@RestController
public class WalletCommandController extends BaseApiController {

    private static final Logger LOGGER = LoggerFactory.getLogger(WalletCommandController.class);

    private final ActivateWalletCommand activateWalletCommand;

    private final AllocateLiquidityCommand allocateLiquidityCommand;

    private final CommitTransferCommand commitTransferCommand;

    private final CreateWalletCommand createWalletCommand;

    private final DeactivateWalletCommand deactivateWalletCommand;

    private final DepositCashCommand depositCashCommand;

    private final ReleaseLiquidityCommand releaseLiquidityCommand;

    private final ReserveTransferCommand reserveTransferCommand;

    private final SuspendWalletCommand suspendWalletCommand;

    private final TerminateWalletCommand terminateWalletCommand;

    private final WithdrawCashCommand withdrawCashCommand;

    public WalletCommandController(
        final ActivateWalletCommand activateWalletCommand,
        final AllocateLiquidityCommand allocateLiquidityCommand,
        final CommitTransferCommand commitTransferCommand,
        final CreateWalletCommand createWalletCommand,
        final DeactivateWalletCommand deactivateWalletCommand,
        final DepositCashCommand depositCashCommand,
        final ReleaseLiquidityCommand releaseLiquidityCommand,
        final ReserveTransferCommand reserveTransferCommand,
        final SuspendWalletCommand suspendWalletCommand,
        final TerminateWalletCommand terminateWalletCommand,
        final WithdrawCashCommand withdrawCashCommand) {

        Objects.requireNonNull(activateWalletCommand);
        Objects.requireNonNull(allocateLiquidityCommand);
        Objects.requireNonNull(commitTransferCommand);
        Objects.requireNonNull(createWalletCommand);
        Objects.requireNonNull(deactivateWalletCommand);
        Objects.requireNonNull(depositCashCommand);
        Objects.requireNonNull(releaseLiquidityCommand);
        Objects.requireNonNull(reserveTransferCommand);
        Objects.requireNonNull(suspendWalletCommand);
        Objects.requireNonNull(terminateWalletCommand);
        Objects.requireNonNull(withdrawCashCommand);

        this.activateWalletCommand = activateWalletCommand;
        this.allocateLiquidityCommand = allocateLiquidityCommand;
        this.commitTransferCommand = commitTransferCommand;
        this.createWalletCommand = createWalletCommand;
        this.deactivateWalletCommand = deactivateWalletCommand;
        this.depositCashCommand = depositCashCommand;
        this.releaseLiquidityCommand = releaseLiquidityCommand;
        this.reserveTransferCommand = reserveTransferCommand;
        this.suspendWalletCommand = suspendWalletCommand;
        this.terminateWalletCommand = terminateWalletCommand;
        this.withdrawCashCommand = withdrawCashCommand;
    }

    @PostMapping("/wallet/activate-wallet")
    public ResponseEntity<ActivateWalletCommand.Output> activateWallet(
        @RequestBody final ActivateWalletCommand.Input input) {

        return this.respond(
            LOGGER,
            "ActivateWalletCommand",
            input,
            () -> this.activateWalletCommand.execute(input));
    }

    @PostMapping("/wallet/allocate-liquidity")
    public ResponseEntity<AllocateLiquidityCommand.Output> allocateLiquidity(
        @RequestBody final AllocateLiquidityCommand.Input input) {

        return this.respond(
            LOGGER,
            "AllocateLiquidityCommand",
            input,
            () -> this.allocateLiquidityCommand.execute(input));
    }

    @PostMapping("/wallet/commit-transfer")
    public ResponseEntity<CommitTransferCommand.Output> commitTransfer(
        @RequestBody final CommitTransferCommand.Input input) {

        return this.respond(
            LOGGER,
            "CommitTransferCommand",
            input,
            () -> this.commitTransferCommand.execute(input));
    }

    @PostMapping("/wallet/create-wallet")
    public ResponseEntity<CreateWalletCommand.Output> createWallet(
        @RequestBody final CreateWalletCommand.Input input) {

        return this.respond(
            LOGGER,
            "CreateWalletCommand",
            input,
            () -> this.createWalletCommand.execute(input));
    }

    @PostMapping("/wallet/deactivate-wallet")
    public ResponseEntity<DeactivateWalletCommand.Output> deactivateWallet(
        @RequestBody final DeactivateWalletCommand.Input input) {

        return this.respond(
            LOGGER,
            "DeactivateWalletCommand",
            input,
            () -> this.deactivateWalletCommand.execute(input));
    }

    @PostMapping("/wallet/deposit-cash")
    public ResponseEntity<DepositCashCommand.Output> depositCash(
        @RequestBody final DepositCashCommand.Input input) {

        return this.respond(
            LOGGER,
            "DepositCashCommand",
            input,
            () -> this.depositCashCommand.execute(input));
    }

    @PostMapping("/wallet/release-liquidity")
    public ResponseEntity<ReleaseLiquidityCommand.Output> releaseLiquidity(
        @RequestBody final ReleaseLiquidityCommand.Input input) {

        return this.respond(
            LOGGER,
            "ReleaseLiquidityCommand",
            input,
            () -> this.releaseLiquidityCommand.execute(input));
    }

    @PostMapping("/wallet/reserve-transfer")
    public ResponseEntity<ReserveTransferCommand.Output> reserveTransfer(
        @RequestBody final ReserveTransferCommand.Input input) {

        return this.respond(
            LOGGER,
            "ReserveTransferCommand",
            input,
            () -> this.reserveTransferCommand.execute(input));
    }

    @PostMapping("/wallet/suspend-wallet")
    public ResponseEntity<SuspendWalletCommand.Output> suspendWallet(
        @RequestBody final SuspendWalletCommand.Input input) {

        return this.respond(
            LOGGER,
            "SuspendWalletCommand",
            input,
            () -> this.suspendWalletCommand.execute(input));
    }

    @PostMapping("/wallet/terminate-wallet")
    public ResponseEntity<TerminateWalletCommand.Output> terminateWallet(
        @RequestBody final TerminateWalletCommand.Input input) {

        return this.respond(
            LOGGER,
            "TerminateWalletCommand",
            input,
            () -> this.terminateWalletCommand.execute(input));
    }

    @PostMapping("/wallet/withdraw-cash")
    public ResponseEntity<WithdrawCashCommand.Output> withdrawCash(
        @RequestBody final WithdrawCashCommand.Input input) {

        return this.respond(
            LOGGER,
            "WithdrawCashCommand",
            input,
            () -> this.withdrawCashCommand.execute(input));
    }

}
