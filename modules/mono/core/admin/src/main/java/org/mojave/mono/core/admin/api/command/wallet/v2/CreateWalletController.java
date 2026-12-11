package org.mojave.mono.core.admin.api.command.wallet.v2;

import org.mojave.core.wallet.contract.command.CreateWalletCommand;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController("v2CreateWalletController")
public final class CreateWalletController {

    private final CreateWalletCommand command;

    public CreateWalletController(final CreateWalletCommand command) {

        this.command = command;
    }

    @PostMapping("/wallet/v2/create-wallet")
    public CreateWalletCommand.Output execute(@RequestBody final CreateWalletCommand.Input input) {

        return this.command.execute(input);
    }
}
