package org.mojave.rail.fspiop.transfer.domain.converter;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.mojave.core.wallet.contract.identifier.ReservationId;
import java.math.BigDecimal;

/** Preserves the opaque engine reference without truncating its unsigned 128-bit value. */
@Converter
public final class WalletReservationIdConverter implements AttributeConverter<ReservationId, BigDecimal> {

    @Override
    public BigDecimal convertToDatabaseColumn(final ReservationId value) {

        return value == null ? null : new BigDecimal(value.value());
    }

    @Override
    public ReservationId convertToEntityAttribute(final BigDecimal value) {

        return value == null ? null : new ReservationId(value.toBigIntegerExact());
    }
}
