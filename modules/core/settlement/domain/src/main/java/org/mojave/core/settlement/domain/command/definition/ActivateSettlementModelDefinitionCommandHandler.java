package org.mojave.core.settlement.domain.command.definition;

import org.springframework.validation.annotation.Validated;

import org.mojave.component.jpa.routing.annotation.Write;
import org.mojave.core.settlement.contract.command.definition.ActivateSettlementModelDefinitionCommand;
import org.mojave.core.settlement.contract.exception.definition.SettlementModelDefinitionNotFoundException;
import org.mojave.core.settlement.domain.repository.SettlementModelDefinitionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

@Service
@Validated
public class ActivateSettlementModelDefinitionCommandHandler
    implements ActivateSettlementModelDefinitionCommand {

    private final SettlementModelDefinitionRepository settlementModelDefinitionRepository;

    public ActivateSettlementModelDefinitionCommandHandler(
        final SettlementModelDefinitionRepository settlementModelDefinitionRepository) {

        Objects.requireNonNull(settlementModelDefinitionRepository);

        this.settlementModelDefinitionRepository = settlementModelDefinitionRepository;
    }

    @Override
    @Transactional
    @Write
    public Output execute(final Input input) {

        final var definition = this.settlementModelDefinitionRepository
                                   .findById(input.settlementModelDefinitionId())
                                   .orElseThrow(
                                       () -> new SettlementModelDefinitionNotFoundException(
                                           input.settlementModelDefinitionId()));

        definition.activate();

        return new Output(definition.getId());
    }

}
