package org.mojave.core.wallet.contract.exception;

import org.mojave.component.misc.exception.ErrorTemplate;
import org.mojave.component.misc.exception.UncheckedDomainException;

import java.util.Map;

public class WalletOperationException extends UncheckedDomainException {

    public static final String CODE = "WALLET_OPERATION_FAILED";

    private final String reason;

    public WalletOperationException(final String reason, final String message) {

        super(new ErrorTemplate(CODE, "{0}", new String[]{message}));
        this.reason = reason;
    }

    public static WalletOperationException from(final Map<String, String> extras) {

        return new WalletOperationException(extras.get("reason"), extras.get("message"));
    }

    @Override
    public Map<String, String> extras() {

        return Map.of("reason", this.reason, "message", this.getMessage());
    }
}
