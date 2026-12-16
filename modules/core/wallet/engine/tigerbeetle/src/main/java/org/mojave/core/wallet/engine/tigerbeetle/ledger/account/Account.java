package org.mojave.core.wallet.engine.tigerbeetle.ledger.account;

import com.tigerbeetle.AccountBatch;
import com.tigerbeetle.AccountFlags;
import com.tigerbeetle.UInt128;
import java.math.BigDecimal;
import java.math.BigInteger;

/** The immutable identity and accounting convention of a ledger account. */
public record Account(BigInteger id, AccountCode role) {

    public void verify(final AccountBatch row, final int ledger) {

        if (!this.id.equals(UInt128.asBigInteger(row.getId())) || row.getLedger() != ledger ||
            row.getCode() != this.role.code() || (row.getFlags() & ~AccountFlags.LINKED) != this.role.flags()) {
            throw new IllegalStateException("Incompatible TigerBeetle account " + this.id + " for " + this.role);
        }
    }

    public BigDecimal balance(final BigDecimal creditsLessDebits) {

        return this.role == AccountCode.POSITION ? creditsLessDebits.negate() : creditsLessDebits;
    }
}
