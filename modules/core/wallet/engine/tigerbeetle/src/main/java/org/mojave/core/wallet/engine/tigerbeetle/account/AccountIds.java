package org.mojave.core.wallet.engine.tigerbeetle.account;

import com.tigerbeetle.UInt128;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigInteger;

public final class AccountIds {

    private AccountIds() { }

    public static BigInteger hubCash(final int ledger) {

        return encode(ledger, AccountCode.HUB_CASH, 0);
    }

    public static BigInteger hubSettlement(final int ledger) {

        return encode(ledger, AccountCode.HUB_SETTLEMENT, 0);
    }

    public static BigInteger cash(final WalletId walletId, final int ledger) {

        return encode(ledger, AccountCode.CASH, walletId.getId());
    }

    public static BigInteger liquidity(final WalletId walletId, final int ledger) {

        return encode(ledger, AccountCode.LIQUIDITY, walletId.getId());
    }

    public static BigInteger position(final WalletId walletId, final int ledger) {

        return encode(ledger, AccountCode.POSITION, walletId.getId());
    }

    public static BigInteger settledPosition(final WalletId walletId, final int ledger) {

        return encode(ledger, AccountCode.SETTLED_POSITION, walletId.getId());
    }

    private static BigInteger encode(final int ledger, final AccountCode role, final long owner) {

        if (ledger == 0) {
            throw new IllegalArgumentException("Ledger must be nonzero.");
        }

        // High to low: 16 reserved bits, 32 ledger bits, 16 role bits, 64 owner bits.
        final var high = (Integer.toUnsignedLong(ledger) << 16) | role.code();

        return UInt128.asBigInteger(owner, high);
    }
}
