package org.mojave.mono.core.admin.api.command.wallet.v2;

import org.mojave.core.wallet.contract.command.IncreaseCapacityCommand;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController("v2IncreaseCapacityController")
public final class IncreaseCapacityController {

    private final IncreaseCapacityCommand command;

    public IncreaseCapacityController(final IncreaseCapacityCommand command) {

        this.command = command;
    }

    @PostMapping("/wallet/v2/increase-capacity")
    public IncreaseCapacityCommand.Output execute(@RequestBody final IncreaseCapacityCommand.Input input) {

        return this.command.execute(input);
    }
}
