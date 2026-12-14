package org.mojave.core.wallet.engine.tigerbeetle.account;

import com.tigerbeetle.AccountFlags;

public enum AccountCode {

    HUB_CASH(1001),
    HUB_SETTLEMENT(1002),
    CASH(2001),
    LIQUIDITY(2002),
    POSITION(2003),
    SETTLED_POSITION(2004);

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
