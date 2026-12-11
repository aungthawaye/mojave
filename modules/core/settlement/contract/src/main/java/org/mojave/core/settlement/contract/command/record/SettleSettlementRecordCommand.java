package org.mojave.core.settlement.contract.command.record;

import jakarta.validation.Valid;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import org.mojave.scheme.rule.identifier.settlement.SettlementRecordId;

public interface SettleSettlementRecordCommand {

    String SUBJECT_NAME = "sub-settlement.settle-settlement-record-command";

    String TOPIC_NAME = "tp-settlement.settle-settlement-record-command";

    Output execute(@NotNull @Valid Input input);

    record Input(@JsonProperty(required = true) @NotNull SettlementRecordId settlementRecordId) { }

    record Output(SettlementRecordId settlementRecordId) { }

}
