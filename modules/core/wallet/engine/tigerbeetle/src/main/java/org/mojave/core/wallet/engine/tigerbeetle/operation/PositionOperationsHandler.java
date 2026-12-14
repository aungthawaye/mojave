package org.mojave.core.wallet.engine.tigerbeetle.operation;

import com.tigerbeetle.Client;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.PositionOperations;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletBalance;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountCode;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountReader;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;

public final class PositionOperationsHandler implements PositionOperations {

    private final AccountReader reader;

    public PositionOperationsHandler(final Client client, final int ledger) {

        this.reader = new AccountReader(client, ledger);
    }

    @Override
    public WalletBalance balance(final WalletId walletId) throws WalletIdNotFoundException {

        return this.read(walletId, 0);
    }

    @Override
    public WalletBalance snapshot(final WalletId walletId, final long timestamp) throws WalletIdNotFoundException {

        validateTimestamp(timestamp);

        return this.read(walletId, timestamp);
    }

    @Override
    public BigDecimal positionAt(final WalletId walletId, final long timestamp) throws WalletIdNotFoundException {

        validateTimestamp(timestamp);

        return this.reader.read(walletId, timestamp, true).get(AccountCode.POSITION).creditsLessDebits().negate();
    }

    private WalletBalance read(final WalletId walletId, final long timestamp) throws WalletIdNotFoundException {

        final var accounts = this.reader.read(walletId, timestamp, false);
        final var liquidity = accounts.get(AccountCode.LIQUIDITY);

        return new WalletBalance(walletId, accounts.get(AccountCode.CASH).creditsLessDebits(),
            liquidity.creditsLessDebits(), liquidity.debitsPending(),
            accounts.get(AccountCode.POSITION).creditsLessDebits().negate(),
            accounts.get(AccountCode.SETTLED_POSITION).creditsLessDebits().negate(), timestamp);
    }

    private static void validateTimestamp(final long timestamp) {

        if (timestamp <= 0) {
            throw new IllegalArgumentException("Snapshot timestamp must be positive.");
        }
    }
}
