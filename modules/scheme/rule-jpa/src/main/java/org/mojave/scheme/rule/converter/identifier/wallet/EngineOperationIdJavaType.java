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

package org.mojave.scheme.rule.converter.identifier.wallet;

import org.hibernate.type.descriptor.WrapperOptions;
import org.hibernate.type.descriptor.java.AbstractClassJavaType;
import org.hibernate.type.descriptor.java.ImmutableMutabilityPlan;
import org.hibernate.type.descriptor.jdbc.DecimalJdbcType;
import org.hibernate.type.descriptor.jdbc.JdbcType;
import org.hibernate.type.descriptor.jdbc.JdbcTypeIndicators;
import org.mojave.scheme.rule.identifier.wallet.EngineOperationId;

import java.math.BigDecimal;
import java.math.BigInteger;

public class EngineOperationIdJavaType extends AbstractClassJavaType<EngineOperationId> {

    public static final EngineOperationIdJavaType INSTANCE = new EngineOperationIdJavaType();

    public EngineOperationIdJavaType() {

        super(EngineOperationId.class, ImmutableMutabilityPlan.instance());
    }

    @Override
    public EngineOperationId fromString(final CharSequence string) {

        return (string == null) ? null : new EngineOperationId(new BigInteger(string.toString()));
    }

    @Override
    public JdbcType getRecommendedJdbcType(final JdbcTypeIndicators context) {

        return DecimalJdbcType.INSTANCE;
    }

    @Override
    public String toString(final EngineOperationId value) {

        return value == null ? null : String.valueOf(value.getId());
    }

    @Override
    @SuppressWarnings("unchecked")
    public <X> X unwrap(final EngineOperationId value, final Class<X> type, final WrapperOptions options) {

        if (value == null) {
            return null;
        }

        final var primitive = value.getId();

        if (type == Long.class) {
            return (X) Long.valueOf(primitive.longValueExact());
        }

        if (type == BigDecimal.class) {
            return (X) new BigDecimal(primitive);
        }

        if (type.isAssignableFrom(BigInteger.class)) {
            return (X) primitive;
        }

        throw new IllegalArgumentException("Unsupported unwrap to " + type);
    }

    @Override
    public EngineOperationId wrap(final Object value, final WrapperOptions options) {

        return switch (value) {
            case null -> null;
            case EngineOperationId engineOperationId -> engineOperationId;
            case Number n -> new EngineOperationId(new BigDecimal(n.toString()).toBigIntegerExact());
            default ->
                throw new IllegalArgumentException("Unsupported wrap from " + value.getClass());
        };

    }

}
