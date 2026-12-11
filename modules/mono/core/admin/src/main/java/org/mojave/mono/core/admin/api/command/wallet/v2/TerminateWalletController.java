package org.mojave.mono.core.admin.api.command.wallet.v2;

import org.mojave.core.wallet.contract.command.TerminateWalletCommand;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController("v2TerminateWalletController")
public final class TerminateWalletController {

    private final TerminateWalletCommand command;

    public TerminateWalletController(final TerminateWalletCommand command) {

        this.command = command;
    }

    @PostMapping("/wallet/v2/terminate-wallet")
    public TerminateWalletCommand.Output execute(@RequestBody final TerminateWalletCommand.Input input) {

        return this.command.execute(input);
    }
}
