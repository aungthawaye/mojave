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

package org.mojave.scheme.rule.identifier.wallet;

import com.fasterxml.jackson.annotation.JsonCreator;
import org.jspecify.annotations.NonNull;
import org.mojave.component.misc.ddd.EntityId;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.exc.InvalidFormatException;

import java.math.BigInteger;

@JsonDeserialize(using = EngineOperationId.Deserializer.class)
public class EngineOperationId extends EntityId<BigInteger> {

    private final BigInteger id;

    public EngineOperationId(final long id) {

        this(BigInteger.valueOf(id));
    }

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public EngineOperationId(final BigInteger id) {

        this.id = id;
    }

    @Override
    public final BigInteger getId() {

        return this.id;
    }

    public static class Deserializer extends ValueDeserializer<EngineOperationId> {

        @Override
        public EngineOperationId deserialize(final JsonParser p, final DeserializationContext ctx)
            throws JacksonException {

            final var field = p.currentName();
            final var text = p.getValueAsString();

            if (text == null || text.isBlank()) {
                return null;
            }

            try {
                return new EngineOperationId(new BigInteger(text));
            } catch (final NumberFormatException e) {
                throw InvalidFormatException.from(
                    p, "'" + field + "' has invalid format. Must be number.", e);
            }
        }

    }

    @Component
    public static class ParamConverter implements Converter<String, EngineOperationId> {

        @Override
        public EngineOperationId convert(final @NonNull String source) {

            return new EngineOperationId(new BigInteger(source));
        }

    }

}

