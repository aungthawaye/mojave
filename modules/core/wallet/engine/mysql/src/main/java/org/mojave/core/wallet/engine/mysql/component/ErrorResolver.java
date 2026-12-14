package org.mojave.core.wallet.engine.mysql.component;

import java.sql.SQLException;

public final class ErrorResolver {

    private ErrorResolver() {
    }

    public static ErrorDetails resolve(final Throwable exception) {

        for (var cause = exception; cause != null; cause = cause.getCause()) {

            if (cause instanceof SQLException sqlException) {

                for (var error = sqlException; error != null; error = error.getNextException()) {

                    if ("45000".equals(error.getSQLState())) {
                        return new ErrorDetails(error.getErrorCode(), error.getMessage());
                    }
                }
            }
        }

        return new ErrorDetails(
            Codes.UNKNOWN_ERROR, exception == null ? null : exception.getMessage());
    }

    public record ErrorDetails(int code, String message) { }

    public static final class Codes {

        public static final int UNKNOWN_ERROR = 0;

        public static final int DUPLICATE_WALLET_ID = 30001;

        public static final int WALLET_ID_NOT_FOUND = 30002;

        public static final int CASH_BALANCE_LIMIT_EXCEEDED = 30006;

        public static final int INSUFFICIENT_CASH = 30007;

        public static final int INSUFFICIENT_LIQUIDITY = 30008;

        public static final int INVALID_RESERVATION = 30009;

        public static final int SETTLEMENT_CONFLICT = 30010;

        private Codes() {
        }

    }

}
