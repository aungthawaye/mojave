package org.mojave.mono.core.admin.api.command.wallet.v2;

import org.mojave.core.wallet.contract.command.DecreaseCapacityCommand;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController("v2DecreaseCapacityController")
public final class DecreaseCapacityController {

    private final DecreaseCapacityCommand command;

    public DecreaseCapacityController(final DecreaseCapacityCommand command) {

        this.command = command;
    }

    @PostMapping("/wallet/v2/decrease-capacity")
    public DecreaseCapacityCommand.Output execute(@RequestBody final DecreaseCapacityCommand.Input input) {

        return this.command.execute(input);
    }
}
