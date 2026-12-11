package org.mojave.mono.core.admin.api.command.wallet.v2;

import org.mojave.core.wallet.contract.command.WithdrawFundsCommand;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController("v2WithdrawFundsController")
public final class WithdrawFundsController {

    private final WithdrawFundsCommand command;

    public WithdrawFundsController(final WithdrawFundsCommand command) {

        this.command = command;
    }

    @PostMapping("/wallet/v2/withdraw-funds")
    public WithdrawFundsCommand.Output execute(@RequestBody final WithdrawFundsCommand.Input input) {

        return this.command.execute(input);
    }
}
