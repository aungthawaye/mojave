package org.mojave.mono.core.admin.api.command.wallet.v2;

import org.mojave.core.wallet.contract.command.DepositFundsCommand;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController("v2DepositFundsController")
public final class DepositFundsController {

    private final DepositFundsCommand command;

    public DepositFundsController(final DepositFundsCommand command) {

        this.command = command;
    }

    @PostMapping("/wallet/v2/deposit-funds")
    public DepositFundsCommand.Output execute(@RequestBody final DepositFundsCommand.Input input) {

        return this.command.execute(input);
    }
}
