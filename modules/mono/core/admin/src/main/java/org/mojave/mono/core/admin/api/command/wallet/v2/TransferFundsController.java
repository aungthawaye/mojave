package org.mojave.mono.core.admin.api.command.wallet.v2;

import org.mojave.core.wallet.contract.command.TransferFundsCommand;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController("v2TransferFundsController")
public final class TransferFundsController {

    private final TransferFundsCommand command;

    public TransferFundsController(final TransferFundsCommand command) {

        this.command = command;
    }

    @PostMapping("/wallet/v2/transfer-funds")
    public TransferFundsCommand.Output execute(@RequestBody final TransferFundsCommand.Input input) {

        return this.command.execute(input);
    }
}
