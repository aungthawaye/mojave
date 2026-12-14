package org.mojave.core.wallet.engine.tigerbeetle.operation;

import com.tigerbeetle.AccountFilter;
import com.tigerbeetle.Client;
import com.tigerbeetle.IdBatch;
import com.tigerbeetle.TransferBatch;
import com.tigerbeetle.UInt128;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementConflictException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementDirection;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReceipt;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.support.Amounts;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferCode;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferIds;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.util.Optional;

record SettlementReceiptReader(Client client, int ledger) {

    Optional<SettlementReceipt> find(final WalletId wallet, final SettlementWindowId current)
        throws InterruptedException, SettlementConflictException {

        final var operation = TransferIds.settlement(this.ledger, current, wallet);
        final var transfers = this.client.lookupTransfers(new IdBatch(UInt128.asBytes(operation.id())));

        if (!transfers.next()) {
            return Optional.empty();
        }

        return Optional.of(this.read(wallet, current, transfers));
    }

    Optional<SettlementReceipt> latest(final WalletId wallet)
        throws InterruptedException, SettlementConflictException {

        final var filter = filter(AccountIds.settledPosition(wallet, this.ledger));
        final var transfers = this.client.getAccountTransfers(filter);

        if (!transfers.next()) {
            return Optional.empty();
        }

        final var current = new SettlementWindowId(transfers.getUserData128(UInt128.MostSignificant));

        return Optional.of(this.read(wallet, current, transfers));
    }

    private SettlementReceipt read(final WalletId wallet, final SettlementWindowId current, final TransferBatch transfer)
        throws InterruptedException, SettlementConflictException {

        final var payable = transfer.getCode() == TransferCode.SETTLEMENT_PAYABLE.code();
        final var settled = AccountIds.settledPosition(wallet, this.ledger);
        final var hub = AccountIds.hubSettlement(this.ledger);
        final var operation = TransferIds.settlement(this.ledger, current, wallet);

        if ((!payable && transfer.getCode() != TransferCode.SETTLEMENT_RECEIVABLE.code()) ||
            transfer.getLedger() != this.ledger || transfer.getFlags() != 0 || transfer.getAmount().signum() <= 0 ||
            !operation.id().equals(UInt128.asBigInteger(transfer.getId())) ||
            transfer.getUserData128(UInt128.MostSignificant) != current.getId() ||
            transfer.getUserData64() != wallet.getId() || transfer.getUserData32() != 0 ||
            !UInt128.asBigInteger(transfer.getDebitAccountId()).equals(payable ? settled : hub) ||
            !UInt128.asBigInteger(transfer.getCreditAccountId()).equals(payable ? hub : settled)) {
            throw new SettlementConflictException("Invalid TigerBeetle settlement " + operation.id());
        }

        final var previous = new SettlementWindowId(transfer.getUserData128(UInt128.LeastSignificant));
        final var direction = payable ? SettlementDirection.PAYABLE : SettlementDirection.RECEIVABLE;
        final var amount = Amounts.fromUnits(transfer.getAmount());
        final var timestamp = transfer.getTimestamp();
        final var after = this.offsetAt(settled, timestamp);
        final var before = payable ? after.subtract(amount) : after.add(amount);

        return new SettlementReceipt(operation, previous, current, wallet, direction, amount, before, after,
            timestamp, Instant.ofEpochSecond(0, timestamp));
    }

    private BigDecimal offsetAt(final BigInteger settled, final long timestamp) throws InterruptedException {

        final var filter = filter(settled);
        filter.setTimestampMin(timestamp);
        filter.setTimestampMax(timestamp);

        final var history = this.client.getAccountBalances(filter);

        if (!history.next() || history.getTimestamp() != timestamp) {
            throw new IllegalStateException("Missing settlement history at " + timestamp);
        }

        return Amounts.fromUnits(history.getDebitsPosted().subtract(history.getCreditsPosted()));
    }

    private static AccountFilter filter(final BigInteger account) {

        final var filter = new AccountFilter();
        filter.setAccountId(UInt128.asBytes(account));
        filter.setDebits(true);
        filter.setCredits(true);
        filter.setReversed(true);
        filter.setLimit(1);

        return filter;
    }
}
