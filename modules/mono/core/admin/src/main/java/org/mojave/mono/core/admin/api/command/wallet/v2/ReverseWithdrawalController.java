package org.mojave.mono.core.admin.api.command.wallet.v2;

import org.mojave.core.wallet.contract.command.ReverseWithdrawalCommand;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController("v2ReverseWithdrawalController")
public final class ReverseWithdrawalController {

    private final ReverseWithdrawalCommand command;

    public ReverseWithdrawalController(final ReverseWithdrawalCommand command) {

        this.command = command;
    }

    @PostMapping("/wallet/v2/reverse-withdrawal")
    public ReverseWithdrawalCommand.Output execute(@RequestBody final ReverseWithdrawalCommand.Input input) {

        return this.command.execute(input);
    }
}
