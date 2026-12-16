package org.mojave.core.wallet.engine.tigerbeetle.ledger.functions;

import com.tigerbeetle.AccountFilter;
import com.tigerbeetle.CreateTransferStatus;
import com.tigerbeetle.IdBatch;
import com.tigerbeetle.TransferBatch;
import com.tigerbeetle.UInt128;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashBalanceLimitExceededException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientCashException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientLiquidityException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.engine.tigerbeetle.exception.CashReceiptUnavailableException;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.Wallet;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.account.Account;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.transfer.TransferCode;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.transfer.TransferIds;
import org.mojave.core.wallet.engine.tigerbeetle.support.Amounts;
import org.mojave.scheme.rule.constant.CurrencyDecimal;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;

public final class CashFunction {

    private static final BigInteger MAX_UNITS = BigInteger.TEN.pow(CurrencyDecimal.PRECISION).subtract(BigInteger.ONE);

    private CashFunction() { }

    public record CashReceipt(WalletOperationId operationId, BigDecimal previousBalance,
                              BigDecimal currentBalance, Instant actionAt) { }

    record Posted(WalletOperationId operation, long timestamp) { }

    private record Result(CreateTransferStatus status, long timestamp) { }

    public static CashReceipt deposit(final Wallet wallet, final BigDecimal amount, final byte[] metadata)
        throws WalletIdNotFoundException, CashBalanceLimitExceededException {

        final var units = Amounts.toUnits(amount);
        final var hub = wallet.ledger().hub().cash();

        final var batch = new TransferBatch(1);
        batch.add();
        batch.setLedger(wallet.ledger().id());
        batch.setDebitAccountId(UInt128.asBytes(hub.id()));
        batch.setCreditAccountId(UInt128.asBytes(wallet.cash().id()));
        batch.setAmount(units);
        batch.setCode(TransferCode.DEPOSIT_CASH.code());
        batch.setUserData128(metadata);

        final Posted posted;

        try {
            posted = postCredit(wallet, batch);
        } catch (final InsufficientLiquidityException exception) {
            throw new IllegalStateException("Unexpected debit restriction on Hub Cash.", exception);
        }

        final var current = cashAt(wallet, posted.operation(), posted.timestamp());
        final var previous = current.subtract(Amounts.fromUnits(units));

        return new CashReceipt(posted.operation(), previous, current, Instant.ofEpochSecond(0, posted.timestamp()));
    }

    public static CashReceipt withdraw(final Wallet wallet, final BigDecimal amount, final byte[] metadata)
        throws WalletIdNotFoundException, InsufficientCashException {

        final var units = Amounts.toUnits(amount);
        final var hub = wallet.ledger().hub().cash();

        final var batch = new TransferBatch(1);
        batch.add();
        batch.setLedger(wallet.ledger().id());
        batch.setDebitAccountId(UInt128.asBytes(wallet.cash().id()));
        batch.setCreditAccountId(UInt128.asBytes(hub.id()));
        batch.setAmount(units);
        batch.setCode(TransferCode.WITHDRAW_CASH.code());
        batch.setUserData128(metadata);

        final var posted = postDebit(wallet, batch);
        final var current = cashAt(wallet, posted.operation(), posted.timestamp());
        final var previous = current.add(Amounts.fromUnits(units));

        return new CashReceipt(posted.operation(), previous, current, Instant.ofEpochSecond(0, posted.timestamp()));
    }

    public static CashReceipt recover(final Wallet wallet, final WalletOperationId operation)
        throws InterruptedException {

        final var ledger = wallet.ledger();
        final var cash = wallet.cash().id();
        final var hub = ledger.hub().cash().id();
        final var transfers = ledger.client().lookupTransfers(new IdBatch(UInt128.asBytes(operation.id())));

        if (!transfers.next()) {
            throw new IllegalArgumentException("Unknown cash operation " + operation.id());
        }

        final var deposit = transfers.getCode() == TransferCode.DEPOSIT_CASH.code();

        if ((!deposit && transfers.getCode() != TransferCode.WITHDRAW_CASH.code()) ||
            transfers.getLedger() != ledger.id() || transfers.getFlags() != 0 ||
            !UInt128.asBigInteger(transfers.getDebitAccountId()).equals(deposit ? hub : cash) ||
            !UInt128.asBigInteger(transfers.getCreditAccountId()).equals(deposit ? cash : hub)) {
            throw new IllegalArgumentException("Operation does not match this wallet's cash journal.");
        }

        final var timestamp = transfers.getTimestamp();
        final var amount = Amounts.fromUnits(transfers.getAmount());
        final var current = cashAt(wallet, operation, timestamp);
        final var previous = deposit ? current.subtract(amount) : current.add(amount);

        return new CashReceipt(operation, previous, current, Instant.ofEpochSecond(0, timestamp));
    }

    private static BigDecimal cashAt(final Wallet wallet, final WalletOperationId operation, final long timestamp) {

        try {
            return AccountFunction.postedBalance(wallet, wallet.cash(), timestamp);
        } catch (final InterruptedException | RuntimeException exception) {

            if (exception instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }

            throw new CashReceiptUnavailableException(operation, timestamp, exception);
        }
    }

    static Posted postDebit(final Wallet wallet, final TransferBatch batch)
        throws WalletIdNotFoundException, InsufficientCashException {

        final var operation = TransferIds.newOperation();
        final var result = post(wallet, batch, operation);

        return switch (result.status()) {
            case Created -> new Posted(operation, result.timestamp());
            case DebitAccountNotFound -> throw new WalletIdNotFoundException();
            case ExceedsCredits -> throw new InsufficientCashException();
            default -> throw new IllegalStateException("Cash debit failed with " + result.status());
        };
    }

    private static Result post(final Wallet wallet, final TransferBatch batch, final WalletOperationId operation) {

        batch.setId(UInt128.asBytes(operation.id()));

        try {

            final var result = wallet.ledger().client().createTransfers(batch);

            if (!result.next()) {
                throw new IllegalStateException("Missing result for cash operation " + operation.id());
            }

            return new Result(result.getStatus(), result.getTimestamp());

        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Unknown outcome for cash operation " + operation.id(), exception);
        }
    }

    static Posted postCredit(final Wallet wallet, final TransferBatch batch)
        throws WalletIdNotFoundException, CashBalanceLimitExceededException, InsufficientLiquidityException {

        final var units = batch.getAmount();
        final var release = batch.getCode() == TransferCode.RELEASE_LIQUIDITY.code();
        var credits = checkedCredits(wallet, units, release);
        var failedIds = 0;

        while (true) {

            final var operation = TransferIds.cashCredit(wallet.cash().id(), credits, failedIds);
            final var result = post(wallet, batch, operation);

            switch (result.status()) {
                case Created -> {
                    return new Posted(operation, result.timestamp());
                }
                case ExceedsCredits -> throw new InsufficientLiquidityException();
                case CreditAccountNotFound -> throw new WalletIdNotFoundException();
                // Only a permanently failed ID can be skipped without a change in posted credits.
                case IdAlreadyFailed -> failedIds = Math.incrementExact(failedIds);
                case Exists, ExistsWithDifferentAmount, ExistsWithDifferentUserData128,
                     ExistsWithDifferentDebitAccountId, ExistsWithDifferentCode -> {

                    final var updated = checkedCredits(wallet, units, release);

                    if (updated.compareTo(credits) <= 0) {
                        throw new IllegalStateException("Conflicting Cash credit ID " + operation.id());
                    }

                    credits = updated;
                    failedIds = 0;
                }
                default -> throw new IllegalStateException("Cash credit failed with " + result.status());
            }
        }
    }

    private static BigInteger checkedCredits(final Wallet wallet, final BigInteger units, final boolean release)
        throws WalletIdNotFoundException, CashBalanceLimitExceededException, InsufficientLiquidityException {

        final var cash = wallet.cash().id();
        final var ids = new IdBatch(release ? 2 : 1);
        ids.add(UInt128.asBytes(cash));

        if (release) {
            ids.add(UInt128.asBytes(wallet.liquidity().id()));
        }

        try {

            final var accounts = wallet.ledger().client().lookupAccounts(ids);

            if (accounts.getLength() == 0) {
                throw new WalletIdNotFoundException();
            }

            if (accounts.getLength() != ids.getLength()) {
                throw new IllegalStateException("Incomplete wallet accounts for Cash credit.");
            }

            BigInteger credits = null;
            BigInteger balance = null;

            while (accounts.next()) {

                final var posted = accounts.getCreditsPosted().subtract(accounts.getDebitsPosted());

                if (cash.equals(UInt128.asBigInteger(accounts.getId()))) {
                    credits = accounts.getCreditsPosted();
                    balance = posted;
                } else if (posted.subtract(accounts.getDebitsPending()).compareTo(units) < 0) {
                    // Avoid consuming a shared ID on a known rejection. TigerBeetle enforces this again at posting.
                    throw new InsufficientLiquidityException();
                }
            }

            if (balance == null || credits == null) {
                throw new IllegalStateException("Missing Cash balance for " + cash);
            }

            if (balance.add(units).compareTo(MAX_UNITS) > 0) {
                throw new CashBalanceLimitExceededException("Credit exceeds the maximum Cash balance.", null);
            }

            return credits;
        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Interrupted while reading Cash account " + cash, exception);
        }
    }
}
