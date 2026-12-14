package org.mojave.core.wallet.engine.tigerbeetle.transfer;

public enum TransferCode {

    DEPOSIT_CASH(1001),
    WITHDRAW_CASH(1002),
    ALLOCATE_LIQUIDITY(1003),
    RELEASE_LIQUIDITY(1004),
    PAYMENT_SEND(2001),
    PAYMENT_RECEIVE(2002),
    SETTLEMENT_PAYABLE(3001),
    SETTLEMENT_RECEIVABLE(3002),
    SETTLEMENT_CUTOFF(3003),
    SETTLEMENT_ORDER(3004);

    private final int code;

    TransferCode(final int code) {

        this.code = code;
    }

    public int code() {

        return this.code;
    }
}
