package org.mojave.core.wallet.engine.tigerbeetle.task;

import com.tigerbeetle.AccountFilter;
import com.tigerbeetle.Client;
import com.tigerbeetle.IdBatch;
import com.tigerbeetle.UInt128;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.support.Amounts;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferCode;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigInteger;
import java.time.Instant;

public record CashReceiptReader(Client client, int ledger) {

    public CashReceipt recover(final WalletId walletId, final WalletOperationId operation)
        throws InterruptedException {

        final var cash = AccountIds.cash(walletId, this.ledger);
        final var hub = AccountIds.hubCash(this.ledger);
        final var transfers = this.client.lookupTransfers(new IdBatch(UInt128.asBytes(operation.id())));

        if (!transfers.next()) {
            throw new IllegalArgumentException("Unknown cash operation " + operation.id());
        }

        final var deposit = transfers.getCode() == TransferCode.DEPOSIT_CASH.code();

        if ((!deposit && transfers.getCode() != TransferCode.WITHDRAW_CASH.code()) ||
            transfers.getLedger() != this.ledger || transfers.getFlags() != 0 ||
            !UInt128.asBigInteger(transfers.getDebitAccountId()).equals(deposit ? hub : cash) ||
            !UInt128.asBigInteger(transfers.getCreditAccountId()).equals(deposit ? cash : hub)) {
            throw new IllegalArgumentException("Operation does not match this wallet's cash journal.");
        }

        return read(this.client, operation, transfers.getTimestamp(), cash, deposit, transfers.getAmount());
    }

    static CashReceipt read(final Client client, final WalletOperationId operation, final long timestamp,
                            final BigInteger cash, final boolean deposit, final BigInteger units) {

        final var filter = new AccountFilter();
        filter.setAccountId(UInt128.asBytes(cash));
        filter.setCredits(true);
        filter.setDebits(true);
        filter.setTimestampMin(timestamp);
        filter.setTimestampMax(timestamp);
        filter.setLimit(1);

        try {

            final var history = client.getAccountBalances(filter);

            if (!history.next() || history.getTimestamp() != timestamp) {
                throw new IllegalStateException("Missing Cash history at " + timestamp);
            }

            final var current = history.getCreditsPosted().subtract(history.getDebitsPosted());
            final var previous = deposit ? current.subtract(units) : current.add(units);

            return new CashReceipt(operation, Amounts.fromUnits(previous), Amounts.fromUnits(current),
                Instant.ofEpochSecond(0, timestamp));
        } catch (final InterruptedException | RuntimeException exception) {

            if (exception instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }

            throw new CashReceiptUnavailableException(operation, timestamp, exception);
        }
    }
}
