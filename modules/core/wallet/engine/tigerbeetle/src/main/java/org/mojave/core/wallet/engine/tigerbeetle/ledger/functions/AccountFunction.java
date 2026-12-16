package org.mojave.core.wallet.engine.tigerbeetle.ledger.functions;

import com.tigerbeetle.AccountBatch;
import com.tigerbeetle.AccountFilter;
import com.tigerbeetle.AccountFlags;
import com.tigerbeetle.CreateAccountStatus;
import com.tigerbeetle.IdBatch;
import com.tigerbeetle.UInt128;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.DuplicateWalletIdException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.Hub;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.Ledger;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.Wallet;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.account.Account;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.account.AccountCode;
import org.mojave.core.wallet.engine.tigerbeetle.support.Amounts;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;

public final class AccountFunction {

    private AccountFunction() { }

    private static final BigDecimal ZERO = Amounts.fromUnits(BigInteger.ZERO);

    public record AccountReceipt(long timestamp, Instant actionAt) { }

    public record BalanceReceipt(WalletId walletId, BigDecimal cash, BigDecimal liquidity,
                                 BigDecimal reserved, BigDecimal position, long timestamp) {

        public BigDecimal availableLiquidity() {

            return this.liquidity.subtract(this.reserved);
        }
    }

    record Balance(BigDecimal creditsLessDebits, BigDecimal debitsPending) { }

    public static AccountReceipt initializeHub(final Hub hub) {

        final var ledger = hub.ledger();
        final var cash = hub.cash();
        final var ids = new IdBatch(UInt128.asBytes(cash.id()));

        try {

            var accounts = ledger.client().lookupAccounts(ids);

            if (!accounts.next()) {

                create(ledger, List.of(cash), new byte[UInt128.SIZE]);
                accounts = ledger.client().lookupAccounts(ids);

                if (!accounts.next()) {
                    throw new IllegalStateException("Missing Hub Cash for ledger " + ledger.id());
                }
            }

            cash.verify(accounts, ledger.id());

            final var timestamp = accounts.getTimestamp();

            return new AccountReceipt(timestamp, Instant.ofEpochSecond(0, timestamp));

        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Interrupted while provisioning Hub Cash.", exception);
        }
    }

    public static AccountReceipt createWallet(final Wallet wallet, final byte[] metadata)
        throws DuplicateWalletIdException {

        try {

            final var created = create(wallet.ledger(), wallet.accounts(), metadata);

            if (created.isPresent()) {

                final var timestamp = created.getAsLong();

                return new AccountReceipt(timestamp, Instant.ofEpochSecond(0, timestamp));
            }

            // A collision is a duplicate only when every expected account is compatible.
            read(wallet, 0, EnumSet.noneOf(AccountCode.class));

            throw new DuplicateWalletIdException();

        } catch (final WalletIdNotFoundException missing) {
            throw new IllegalStateException("Missing accounts after wallet collision " + wallet.id(), missing);
        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Interrupted creating wallet " + wallet.id(), exception);
        }
    }

    public static BalanceReceipt balance(final Wallet wallet) throws WalletIdNotFoundException {

        return balances(wallet, 0);
    }

    public static BalanceReceipt snapshot(final Wallet wallet, final long timestamp) throws WalletIdNotFoundException {

        validateTimestamp(timestamp);

        return balances(wallet, timestamp);
    }

    private static BalanceReceipt balances(final Wallet wallet, final long timestamp) throws WalletIdNotFoundException {

        final var accounts = read(wallet, timestamp, EnumSet.allOf(AccountCode.class));
        final var liquidity = accounts.get(AccountCode.LIQUIDITY);
        final var position = wallet.position().balance(accounts.get(AccountCode.POSITION).creditsLessDebits());

        return new BalanceReceipt(wallet.id(), accounts.get(AccountCode.CASH).creditsLessDebits(),
            liquidity.creditsLessDebits(), liquidity.debitsPending(), position, timestamp);
    }

    static void validateTimestamp(final long timestamp) {

        if (timestamp <= 0) {
            throw new IllegalArgumentException("Snapshot timestamp must be positive.");
        }
    }

    private static OptionalLong create(final Ledger ledger, final List<Account> entries, final byte[] fingerprint)
        throws InterruptedException {

        final var batch = new AccountBatch(entries.size());

        for (final var entry : entries) {

            final var linked = batch.getLength() + 1 < entries.size();

            batch.add();
            batch.setId(UInt128.asBytes(entry.id()));
            batch.setLedger(ledger.id());
            batch.setCode(entry.role().code());
            batch.setFlags(entry.role().flags() | (linked ? AccountFlags.LINKED : 0));
            batch.setUserData128(fingerprint);
        }

        final var results = ledger.client().createAccounts(batch);

        if (results.getLength() != entries.size()) {
            throw new IllegalStateException("Incomplete TigerBeetle account creation response.");
        }

        long timestamp = 0;

        while (results.next()) {

            final var status = results.getStatus();

            if (status == CreateAccountStatus.LinkedEventFailed) {
                continue;
            }

            if (status == CreateAccountStatus.Exists || status == CreateAccountStatus.ExistsWithDifferentFlags ||
                status == CreateAccountStatus.ExistsWithDifferentUserData128 ||
                status == CreateAccountStatus.ExistsWithDifferentUserData64 ||
                status == CreateAccountStatus.ExistsWithDifferentUserData32 ||
                status == CreateAccountStatus.ExistsWithDifferentCode ||
                status == CreateAccountStatus.ExistsWithDifferentLedger) {
                return OptionalLong.empty();
            }

            if (status != CreateAccountStatus.Created) {
                throw new IllegalStateException("TigerBeetle account creation failed with " + status);
            }

            timestamp = results.getTimestamp();
        }

        if (timestamp == 0) {
            throw new IllegalStateException("TigerBeetle returned no account creation timestamp.");
        }

        return OptionalLong.of(timestamp);
    }

    static Map<AccountCode, Balance> read(final Wallet wallet, final long timestamp,
                                           final EnumSet<AccountCode> requested) throws WalletIdNotFoundException {

        final var ids = new IdBatch(wallet.accounts().size());

        for (final var account : wallet.accounts()) {
            ids.add(UInt128.asBytes(account.id()));
        }

        try {

            final var accounts = wallet.ledger().client().lookupAccounts(ids);

            if (accounts.getLength() == 0) {
                throw new WalletIdNotFoundException();
            }

            if (accounts.getLength() != wallet.accounts().size()) {
                throw new IllegalStateException("Incomplete wallet " + wallet.id());
            }

            final var balances = new EnumMap<AccountCode, Balance>(AccountCode.class);

            while (accounts.next()) {

                final var id = accounts.getId();
                final var account = wallet.account(UInt128.asBigInteger(id));
                account.verify(accounts, wallet.ledger().id());

                final var role = account.role();

                if (!requested.contains(role)) {
                    continue;
                }

                if (timestamp == 0) {
                    balances.put(role, balance(accounts.getCreditsPosted(), accounts.getDebitsPosted(),
                        accounts.getDebitsPending()));
                } else if (accounts.getTimestamp() > timestamp) {
                    balances.put(role, new Balance(ZERO, ZERO));
                } else {
                    balances.put(role, historical(wallet.ledger(), id, timestamp));
                }
            }

            return balances;
        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Interrupted reading wallet " + wallet.id(), exception);
        }
    }

    static BigDecimal postedBalance(final Wallet wallet, final Account account, final long timestamp)
        throws InterruptedException {

        final var filter = new AccountFilter();
        filter.setAccountId(UInt128.asBytes(account.id()));
        filter.setCredits(true);
        filter.setDebits(true);
        filter.setTimestampMin(timestamp);
        filter.setTimestampMax(timestamp);
        filter.setLimit(1);

        final var history = wallet.ledger().client().getAccountBalances(filter);

        if (!history.next() || history.getTimestamp() != timestamp) {
            throw new IllegalStateException("Missing " + account.role() + " history at " + timestamp);
        }

        return Amounts.fromUnits(history.getCreditsPosted().subtract(history.getDebitsPosted()));
    }

    static Balance historical(final Ledger ledger, final byte[] id, final long timestamp)
        throws InterruptedException {

        final var filter = new AccountFilter();
        filter.setAccountId(id);
        filter.setDebits(true);
        filter.setCredits(true);
        filter.setTimestampMax(timestamp);
        filter.setReversed(true);
        filter.setLimit(1);

        final var history = ledger.client().getAccountBalances(filter);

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
