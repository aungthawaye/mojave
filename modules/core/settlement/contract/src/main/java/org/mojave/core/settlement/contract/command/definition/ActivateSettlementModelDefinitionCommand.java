package org.mojave.core.settlement.contract.command.definition;

import jakarta.validation.Valid;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import org.mojave.scheme.rule.identifier.settlement.SettlementDefinitionId;

public interface ActivateSettlementModelDefinitionCommand {

    String SUBJECT_NAME = "sub-settlement.activate-settlement-model-definition-command";

    String TOPIC_NAME = "tp-settlement.activate-settlement-model-definition-command";

    Output execute(@NotNull @Valid Input input);

    record Input(@JsonProperty(required = true) @NotNull SettlementDefinitionId settlementModelDefinitionId) { }

    record Output(SettlementDefinitionId settlementModelDefinitionId) { }

}
