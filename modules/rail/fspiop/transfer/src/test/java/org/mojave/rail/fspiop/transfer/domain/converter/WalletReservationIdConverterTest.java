package org.mojave.rail.fspiop.transfer.domain.converter;

import org.junit.jupiter.api.Test;
import org.mojave.core.wallet.contract.identifier.ReservationId;
import java.math.BigDecimal;
import java.math.BigInteger;
import static org.junit.jupiter.api.Assertions.*;

class WalletReservationIdConverterTest {

    @Test
    void preservesFullUnsigned128BitReferences() {

        final var converter = new WalletReservationIdConverter();
        final var id = new ReservationId(BigInteger.ONE.shiftLeft(128).subtract(BigInteger.ONE));

        assertEquals(id, converter.convertToEntityAttribute(converter.convertToDatabaseColumn(id)));
        assertEquals(new ReservationId(BigInteger.valueOf(42)), converter.convertToEntityAttribute(new BigDecimal("42")));
    }

    @Test
    void nullIsPreservedAndFractionalValuesAreRejected() {

        final var converter = new WalletReservationIdConverter();

        assertNull(converter.convertToDatabaseColumn(null));
        assertNull(converter.convertToEntityAttribute(null));
        assertThrows(ArithmeticException.class, () -> converter.convertToEntityAttribute(new BigDecimal("1.5")));
    }
}
