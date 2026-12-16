package org.mojave.core.wallet.engine.tigerbeetle.ledger.account;

import com.tigerbeetle.AccountFlags;

public enum AccountCode {

    HUB_CASH(1001),
    CASH(2001),
    LIQUIDITY(2002),
    POSITION(2003);

    private final int code;

    AccountCode(final int code) {

        this.code = code;
    }

    public int code() {

        return this.code;
    }

    public int flags() {

        return switch (this) {
            case CASH, LIQUIDITY -> AccountFlags.HISTORY | AccountFlags.DEBITS_MUST_NOT_EXCEED_CREDITS;
            default -> AccountFlags.HISTORY;
        };
    }
}
