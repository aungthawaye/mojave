package org.mojave.mono.core.admin.api.command.wallet.v2;

import org.mojave.core.wallet.contract.command.ReserveTransferCommand;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController("v2ReserveTransferController")
public final class ReserveTransferController {

    private final ReserveTransferCommand command;

    public ReserveTransferController(final ReserveTransferCommand command) {

        this.command = command;
    }

    @PostMapping("/wallet/v2/reserve-transfer")
    public ReserveTransferCommand.Output execute(@RequestBody final ReserveTransferCommand.Input input) {

        return this.command.execute(input);
    }
}
