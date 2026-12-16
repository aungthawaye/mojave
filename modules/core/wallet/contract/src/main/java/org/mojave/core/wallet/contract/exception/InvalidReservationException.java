package org.mojave.core.wallet.contract.exception;

import lombok.Getter;
import org.mojave.component.misc.exception.ErrorTemplate;
import org.mojave.component.misc.exception.UncheckedDomainException;
import org.mojave.scheme.rule.identifier.wallet.EngineOperationId;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.Map;

@Getter
public class InvalidReservationException extends UncheckedDomainException {

    public static final String CODE = "INVALID_RESERVATION";

    private static final String TEMPLATE =
        "Invalid or already committed reservation ({0}).";

    private final EngineOperationId reservationId;

    public InvalidReservationException(final EngineOperationId reservationId) {

        super(new ErrorTemplate(
            CODE, TEMPLATE, new String[]{reservationId.getId().toString()}));

        this.reservationId = reservationId;
    }

    public static InvalidReservationException from(final Map<String, String> extras) {

        final var reservationId = new EngineOperationId(new BigInteger(extras.get(Keys.RESERVATION_ID)));

        return new InvalidReservationException(reservationId);
    }

    @Override
    public Map<String, String> extras() {

        final var extras = new HashMap<String, String>();

        extras.put(Keys.RESERVATION_ID, this.reservationId.getId().toString());

        return extras;
    }

    public static final class Keys {

        public static final String RESERVATION_ID = "reservationId";

        private Keys() {
        }

    }

}
