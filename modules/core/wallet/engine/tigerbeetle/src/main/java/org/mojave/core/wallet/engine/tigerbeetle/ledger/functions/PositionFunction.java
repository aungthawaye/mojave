package org.mojave.core.wallet.engine.tigerbeetle.ledger.functions;

import com.tigerbeetle.AccountBatch;
import com.tigerbeetle.CreateAccountStatus;
import com.tigerbeetle.IdBatch;
import com.tigerbeetle.QueryFilter;
import com.tigerbeetle.UInt128;
import org.mojave.core.wallet.contract.command.position.CutoffId;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.Ledger;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.Wallet;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.account.Account;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.account.AccountCode;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.account.AccountIds;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import org.mojave.core.wallet.engine.tigerbeetle.support.Amounts;
import java.math.BigInteger;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;

public final class PositionFunction {

    private static final BigDecimal ZERO = Amounts.fromUnits(BigInteger.ZERO);
    private static final int CODE = 3001;
    private static final int PAGE_SIZE = 512;
    private static final int READERS = 16;

    private PositionFunction() { }

    private record Marker(CutoffId id, long timestamp) { }

    public record Position(WalletId walletId, BigDecimal openingPosition, BigDecimal closingPosition,
                           BigDecimal payable, BigDecimal receivable) { }

    public record CutoffReceipt(CutoffId cutoffId, CutoffId previousCutoffId, long timestamp, Instant cutoffAt,
                                BigDecimal totalPayable, BigDecimal totalReceivable, List<Position> positions) {

        public CutoffReceipt {

            positions = List.copyOf(positions);
        }
    }

    public static BigDecimal positionAt(final Wallet wallet, final long timestamp) throws WalletIdNotFoundException {

        AccountFunction.validateTimestamp(timestamp);

        final var balances = AccountFunction.read(wallet, timestamp, EnumSet.of(AccountCode.POSITION));

        return wallet.position().balance(balances.get(AccountCode.POSITION).creditsLessDebits());
    }

    public static CutoffReceipt cutoff(final Ledger ledger, final CutoffId cutoffId) {

        try {

            final var timestamp = markerTimestamp(ledger, cutoffId);
            final var previous = previousMarker(ledger, timestamp);
            final var positions = read(ledger, previous.timestamp(), timestamp);

            var payable = ZERO;
            var receivable = ZERO;

            for (final var position : positions) {
                payable = payable.add(position.payable());
                receivable = receivable.add(position.receivable());
            }

            if (payable.compareTo(receivable) != 0) {
                throw new IllegalStateException("Unbalanced cutoff " + cutoffId);
            }

            return new CutoffReceipt(cutoffId, previous.id(), timestamp, Instant.ofEpochSecond(0, timestamp),
                payable, receivable, positions);

        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Interrupted capturing cutoff " + cutoffId, exception);
        }
    }

    private static BigInteger markerId(final Ledger ledger, final CutoffId cutoffId) {

        final var high = (Integer.toUnsignedLong(ledger.id()) << 16) | CODE;

        return UInt128.asBigInteger(cutoffId.getId(), high);
    }

    // Bound the search by this marker even on replay after newer cutoffs.
    private static Marker previousMarker(final Ledger ledger, final long timestamp) throws InterruptedException {

        final var filter = new QueryFilter();
        filter.setLedger(ledger.id());
        filter.setCode(CODE);
        filter.setTimestampMax(timestamp - 1);
        filter.setReversed(true);
        filter.setLimit(1);

        final var markers = ledger.client().queryAccounts(filter);

        if (!markers.next()) {
            return new Marker(null, 0);
        }

        final var id = UInt128.asBigInteger(markers.getId());
        final var previous = new CutoffId(id.longValue());

        if (!markerId(ledger, previous).equals(id) || markers.getFlags() != 0) {
            throw new IllegalStateException("Invalid previous cutoff marker " + id);
        }

        return new Marker(previous, markers.getTimestamp());
    }

    private static long markerTimestamp(final Ledger ledger, final CutoffId cutoffId) throws InterruptedException {

        final var id = UInt128.asBytes(markerId(ledger, cutoffId));

        final var accounts = new AccountBatch(1);
        accounts.add();
        accounts.setId(id);
        accounts.setLedger(ledger.id());
        accounts.setCode(CODE);

        final var result = ledger.client().createAccounts(accounts);

        if (!result.next()) {
            throw new IllegalStateException("Missing cutoff marker result.");
        }

        if (result.getStatus() == CreateAccountStatus.Created) {
            return result.getTimestamp();
        }

        if (result.getStatus() != CreateAccountStatus.Exists) {
            throw new IllegalStateException("Cannot create cutoff marker " + result.getStatus());
        }

        final var ids = new IdBatch(1);
        ids.add(id);

        final var existing = ledger.client().lookupAccounts(ids);

        if (!existing.next() || existing.getLedger() != ledger.id() || existing.getCode() != CODE) {
            throw new IllegalStateException("Invalid cutoff marker " + cutoffId);
        }

        return existing.getTimestamp();
    }

    private static List<Position> read(final Ledger ledger, final long previous, final long timestamp)
        throws InterruptedException {

        final var filter = new QueryFilter();
        filter.setLedger(ledger.id());
        filter.setCode(AccountCode.POSITION.code());
        filter.setTimestampMax(timestamp);
        filter.setLimit(PAGE_SIZE);

        final var positions = new ArrayList<Position>();

        try (final var workers = Executors.newFixedThreadPool(READERS, Thread.ofVirtual().factory())) {

            while (true) {

                final var accounts = ledger.client().queryAccounts(filter);

                final var reads = new ArrayList<Callable<Position>>(accounts.getLength());

                while (accounts.next()) {

                    final var id = accounts.getId();
                    final var account = UInt128.asBigInteger(id);
                    final var wallet = new WalletId(account.longValue());

                    final var position = new Account(AccountIds.position(wallet, ledger.id()), AccountCode.POSITION);
                    position.verify(accounts, ledger.id());

                    final var created = accounts.getTimestamp();

                    reads.add(() -> {

                        final var opening = created > previous ? ZERO : posted(ledger, position, id, previous);
                        final var closing = posted(ledger, position, id, timestamp);
                        final var change = closing.subtract(opening);

                        return new Position(wallet, opening, closing, change.negate().max(ZERO), change.max(ZERO));
                    });

                    filter.setTimestampMin(created + 1);
                }

                for (final var result : workers.invokeAll(reads)) {
                    positions.add(result.get());
                }

                if (accounts.getLength() < PAGE_SIZE) {
                    break;
                }
            }

        } catch (final ExecutionException exception) {
            throw new IllegalStateException("Unable to read posted position.", exception.getCause());
        }

        positions.sort(Comparator.comparingLong(position -> position.walletId().getId()));

        return positions;
    }

    private static BigDecimal posted(final Ledger ledger, final Account position, final byte[] id, final long timestamp)
        throws InterruptedException {

        final var balance = AccountFunction.historical(ledger, id, timestamp);

        return position.balance(balance.creditsLessDebits());
    }
}
