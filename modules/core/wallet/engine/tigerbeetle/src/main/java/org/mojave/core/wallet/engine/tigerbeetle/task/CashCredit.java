package org.mojave.core.wallet.engine.tigerbeetle.task;

import com.tigerbeetle.IdBatch;
import com.tigerbeetle.UInt128;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashBalanceLimitExceededException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientLiquidityException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferCode;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferIds;
import org.mojave.scheme.rule.constant.CurrencyDecimal;

import java.math.BigInteger;

final class CashCredit {

    private static final BigInteger MAX_UNITS = BigInteger.TEN.pow(CurrencyDecimal.PRECISION).subtract(BigInteger.ONE);

    private CashCredit() { }

    record Posted(WalletOperationId operation, long timestamp) { }

    static Posted post(final CashTransfer transfer)
        throws WalletIdNotFoundException, CashBalanceLimitExceededException, InsufficientLiquidityException {

        var credits = checkedCredits(transfer);
        var failedIds = 0;

        while (true) {

            final var operation = TransferIds.cashCredit(transfer.credit(), credits, failedIds);
            final var result = transfer.post(operation);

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

                    final var updated = checkedCredits(transfer);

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

    private static BigInteger checkedCredits(final CashTransfer transfer)
        throws WalletIdNotFoundException, CashBalanceLimitExceededException, InsufficientLiquidityException {

        final var release = transfer.code() == TransferCode.RELEASE_LIQUIDITY;
        final var ids = new IdBatch(release ? 2 : 1);
        ids.add(UInt128.asBytes(transfer.credit()));

        if (release) {
            ids.add(UInt128.asBytes(transfer.debit()));
        }

        try {

            final var accounts = transfer.client().lookupAccounts(ids);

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

                if (transfer.credit().equals(UInt128.asBigInteger(accounts.getId()))) {
                    credits = accounts.getCreditsPosted();
                    balance = posted;
                } else if (posted.subtract(accounts.getDebitsPending()).compareTo(transfer.units()) < 0) {
                    // Avoid consuming a shared ID on a known rejection. TigerBeetle enforces this again at posting.
                    throw new InsufficientLiquidityException();
                }
            }

            if (balance == null || credits == null) {
                throw new IllegalStateException("Missing Cash balance for " + transfer.credit());
            }

            if (balance.add(transfer.units()).compareTo(MAX_UNITS) > 0) {
                throw new CashBalanceLimitExceededException("Credit exceeds the maximum Cash balance.", null);
            }

            return credits;
        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Interrupted while reading Cash account " + transfer.credit(), exception);
        }
    }
}
