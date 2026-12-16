package org.mojave.core.wallet.engine.tigerbeetle.ledger.transfer;

public enum TransferCode {

    DEPOSIT_CASH(1001),
    WITHDRAW_CASH(1002),
    ALLOCATE_LIQUIDITY(1003),
    RELEASE_LIQUIDITY(1004),
    PAYMENT_SEND(2001),
    PAYMENT_RECEIVE(2002);

    private final int code;

    TransferCode(final int code) {

        this.code = code;
    }

    public int code() {

        return this.code;
    }
}
