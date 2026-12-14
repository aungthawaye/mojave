package org.mojave.core.wallet.engine.tigerbeetle.account;

import com.tigerbeetle.AccountFilter;
import com.tigerbeetle.AccountFlags;
import com.tigerbeetle.Client;
import com.tigerbeetle.IdBatch;
import com.tigerbeetle.UInt128;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.engine.tigerbeetle.support.Amounts;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.EnumMap;
import java.util.Map;

public record AccountReader(Client client, int ledger) {

    private static final BigDecimal ZERO = Amounts.fromUnits(BigInteger.ZERO);

    public record Balance(BigDecimal creditsLessDebits, BigDecimal debitsPending) { }

    public Map<AccountCode, Balance> read(final WalletId walletId, final long timestamp,
                                          final boolean positionOnly) throws WalletIdNotFoundException {

        final var roles = Map.of(
            AccountIds.cash(walletId, this.ledger), AccountCode.CASH,
            AccountIds.liquidity(walletId, this.ledger), AccountCode.LIQUIDITY,
            AccountIds.position(walletId, this.ledger), AccountCode.POSITION,
            AccountIds.settledPosition(walletId, this.ledger), AccountCode.SETTLED_POSITION);

        final var ids = new IdBatch(roles.size());

        for (final var id : roles.keySet()) {
            ids.add(UInt128.asBytes(id));
        }

        try {

            final var accounts = this.client.lookupAccounts(ids);

            if (accounts.getLength() == 0) {
                throw new WalletIdNotFoundException();
            }

            if (accounts.getLength() != roles.size()) {
                throw new IllegalStateException("Incomplete wallet " + walletId);
            }

            final var balances = new EnumMap<AccountCode, Balance>(AccountCode.class);

            while (accounts.next()) {

                final var id = accounts.getId();
                final var role = roles.get(UInt128.asBigInteger(id));

                if (role == null || accounts.getLedger() != this.ledger || accounts.getCode() != role.code() ||
                    (accounts.getFlags() & ~AccountFlags.LINKED) != role.flags()) {
                    throw new IllegalStateException("Invalid account configuration for wallet " + walletId);
                }

                if (positionOnly && role != AccountCode.POSITION) {
                    continue;
                }

                if (timestamp == 0) {
                    balances.put(role, balance(accounts.getCreditsPosted(), accounts.getDebitsPosted(),
                        accounts.getDebitsPending()));
                } else if (accounts.getTimestamp() > timestamp) {
                    balances.put(role, new Balance(ZERO, ZERO));
                } else {
                    balances.put(role, this.historical(id, timestamp));
                }
            }

            return balances;
        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Interrupted reading wallet " + walletId, exception);
        }
    }

    private Balance historical(final byte[] id, final long timestamp) throws InterruptedException {

        final var filter = new AccountFilter();
        filter.setAccountId(id);
        filter.setDebits(true);
        filter.setCredits(true);
        filter.setTimestampMax(timestamp);
        filter.setReversed(true);
        filter.setLimit(1);

        final var history = this.client.getAccountBalances(filter);

        if (!history.next()) {
            // The account exists with HISTORY and has no activity at or before this boundary.
            return new Balance(ZERO, ZERO);
        }

        return balance(history.getCreditsPosted(), history.getDebitsPosted(), history.getDebitsPending());
    }

    private static Balance balance(final BigInteger credits, final BigInteger debits, final BigInteger pending) {

        return new Balance(Amounts.fromUnits(credits.subtract(debits)), Amounts.fromUnits(pending));
    }
}
