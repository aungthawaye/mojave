package org.mojave.mono.core.admin.api.command.wallet.v2;

import org.mojave.core.wallet.contract.command.CommitTransferCommand;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController("v2CommitTransferController")
public final class CommitTransferController {

    private final CommitTransferCommand command;

    public CommitTransferController(final CommitTransferCommand command) {

        this.command = command;
    }

    @PostMapping("/wallet/v2/commit-transfer")
    public CommitTransferCommand.Output execute(@RequestBody final CommitTransferCommand.Input input) {

        return this.command.execute(input);
    }
}
