package org.mojave.mono.core.admin.api.command.wallet.v2;

import org.mojave.core.wallet.contract.command.ReleaseTransferCommand;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController("v2ReleaseTransferController")
public final class ReleaseTransferController {

    private final ReleaseTransferCommand command;

    public ReleaseTransferController(final ReleaseTransferCommand command) {

        this.command = command;
    }

    @PostMapping("/wallet/v2/release-transfer")
    public ReleaseTransferCommand.Output execute(@RequestBody final ReleaseTransferCommand.Input input) {

        return this.command.execute(input);
    }
}
