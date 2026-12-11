/*-
 * ===
 * Mojave
 * ---
 * Copyright (C) 2025 Open Source
 * ---
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * ===
 */

package org.mojave.core.participant.contract.command.fsp;

import jakarta.validation.Valid;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.enums.participant.EndpointType;
import org.mojave.scheme.rule.identifier.participant.FspId;
import org.mojave.scheme.rule.type.participant.FspCode;
import org.mojave.component.misc.constraint.StringSizeConstraints;

public interface CreateFspCommand {

    String SUBJECT_NAME = "sub-participant.create-fsp-command";

    String TOPIC_NAME = "tp-participant.create-fsp-command";

    Output execute(@NotNull @Valid Input input);

    record Input(@JsonProperty(required = true) @NotNull FspCode fspCode,
                 @JsonProperty(required = true) @NotNull @NotBlank @Size(max = StringSizeConstraints.MAX_NAME_TITLE_LENGTH) String name,
                 @JsonProperty(required = true) @NotNull Currency[] currencies,
                 @JsonProperty(required = true) @NotNull Endpoint[] endpoints) {

        public record Endpoint(@JsonProperty(required = true) @NotNull EndpointType type,
                               @JsonProperty(required = true) @NotNull @NotBlank @Size(max = StringSizeConstraints.MAX_HTTP_URL_LENGTH) String baseUrl) { }

    }

    record Output(FspId fspId) { }

}
