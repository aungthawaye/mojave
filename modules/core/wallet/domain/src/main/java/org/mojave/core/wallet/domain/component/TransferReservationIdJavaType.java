package org.mojave.core.wallet.domain.component;

import org.hibernate.type.descriptor.WrapperOptions;
import org.hibernate.type.descriptor.java.AbstractClassJavaType;
import org.hibernate.type.descriptor.java.ImmutableMutabilityPlan;
import org.hibernate.type.descriptor.jdbc.DecimalJdbcType;
import org.hibernate.type.descriptor.jdbc.JdbcType;
import org.hibernate.type.descriptor.jdbc.JdbcTypeIndicators;
import org.mojave.core.wallet.domain.model.TransferReservationId;

import java.math.BigDecimal;
import java.math.BigInteger;

public final class TransferReservationIdJavaType extends AbstractClassJavaType<TransferReservationId> {

    public TransferReservationIdJavaType() {

        super(TransferReservationId.class, ImmutableMutabilityPlan.instance());
    }

    @Override
    public TransferReservationId fromString(final CharSequence string) {

        return (string == null) ? null : new TransferReservationId(new BigInteger(string.toString()));
    }

    @Override
    public JdbcType getRecommendedJdbcType(final JdbcTypeIndicators context) {

        return DecimalJdbcType.INSTANCE;
    }

    @Override
    public String toString(final TransferReservationId value) {

        return value == null ? null : String.valueOf(value.getId());
    }

    @Override
    @SuppressWarnings("unchecked")
    public <X> X unwrap(final TransferReservationId value, final Class<X> type, final WrapperOptions options) {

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
    public TransferReservationId wrap(final Object value, final WrapperOptions options) {

        return switch (value) {
            case null -> null;
            case TransferReservationId reservationId -> reservationId;
            case Number n -> new TransferReservationId(new BigDecimal(n.toString()).toBigIntegerExact());
            default ->
                throw new IllegalArgumentException("Unsupported wrap from " + value.getClass());
        };

    }

}
