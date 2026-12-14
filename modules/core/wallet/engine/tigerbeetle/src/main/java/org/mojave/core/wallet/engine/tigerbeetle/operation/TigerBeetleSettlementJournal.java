package org.mojave.core.wallet.engine.tigerbeetle.operation;

import com.tigerbeetle.Client;
import com.tigerbeetle.CreateTransferStatus;
import com.tigerbeetle.TransferBatch;
import com.tigerbeetle.TransferFlags;
import com.tigerbeetle.UInt128;
import org.mojave.core.wallet.contract.engine.SettlementJournal;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementConflictException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoffNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementDirection;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReceipt;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.support.Amounts;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferCode;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferIds;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigInteger;
import java.util.Optional;

final class TigerBeetleSettlementJournal implements SettlementJournal {

    private final Client client;
    private final int ledger;
    private final SettlementReceiptReader reader;

    TigerBeetleSettlementJournal(final Client client, final int ledger) {

        this.client = client;
        this.ledger = ledger;
        this.reader = new SettlementReceiptReader(client, ledger);
    }

    @Override
    public Optional<SettlementReceipt> find(final WalletId wallet, final SettlementWindowId current)
        throws SettlementConflictException {

        try {
            return this.reader.find(wallet, current);
        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Interrupted reading settlement for wallet " + wallet, exception);
        }
    }

    @Override
    public void post(final Posting posting) throws SettlementConflictException {

        final var current = posting.current().settlementWindowId();

        try {

            final var last = this.reader.latest(posting.walletId());

            if (last.isPresent() && last.get().currentWindowId().equals(current)) {
                // The shared caller verifies the winning receipt, including the opening window.
                return;
            }

            this.validateOpening(posting, last);

            final var pair = this.transfers(posting, last.map(SettlementReceipt::timestamp).orElse(0L));
            final var results = this.client.createTransfers(pair);

            if (results.getLength() != 2) {
                throw new IllegalStateException("Incomplete settlement response for window " + current);
            }

            results.next();
            final var order = results.getStatus();

            results.next();
            final var offset = results.getStatus();

            if (order == CreateTransferStatus.Created && offset == CreateTransferStatus.Created) {
                return;
            }

            if (this.reader.find(posting.walletId(), current).isPresent()) {
                return;
            }

            throw new SettlementConflictException("Settlement rejected for " + current + " (" + order + ", " + offset + ")");
        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Unknown settlement outcome for window " + current, exception);
        }
    }

    private void validateOpening(final Posting posting, final Optional<SettlementReceipt> last)
        throws SettlementConflictException {

        if (last.isEmpty()) {
            if (posting.openingPosition().signum() != 0) {
                throw new SettlementConflictException("Unsettled opening position for wallet " + posting.walletId());
            }

            return;
        }

        final var receipt = last.get();

        try {

            final var cutoff = SettlementOperationsHandler.lookupCutoff(
                this.client, this.ledger, receipt.currentWindowId());

            if (cutoff.timestamp() > posting.previous().timestamp() ||
                receipt.currentSettledPosition().add(posting.openingPosition()).signum() != 0) {
                throw new SettlementConflictException("Overlapping or unsettled window for wallet " + posting.walletId());
            }
        } catch (final SettlementCutoffNotFoundException exception) {
            throw new IllegalStateException("Missing previous settlement marker.", exception);
        }
    }

    private TransferBatch transfers(final Posting posting, final long lastTimestamp) {

        final var wallet = posting.walletId();
        final var current = posting.current().settlementWindowId();
        final var hub = UInt128.asBytes(AccountIds.hubSettlement(this.ledger));
        final var settled = UInt128.asBytes(AccountIds.settledPosition(wallet, this.ledger));
        final var payable = posting.direction() == SettlementDirection.PAYABLE;
        final var code = payable ? TransferCode.SETTLEMENT_PAYABLE : TransferCode.SETTLEMENT_RECEIVABLE;

        // Only one linked pair can extend the observed wallet posting history.
        final var pair = new TransferBatch(2);
        pair.add();
        pair.setId(UInt128.asBytes(TransferIds.settlementOrder(this.ledger, wallet, lastTimestamp).id()));
        pair.setDebitAccountId(settled);
        pair.setCreditAccountId(hub);
        pair.setLedger(this.ledger);
        pair.setAmount(BigInteger.ZERO);
        pair.setCode(TransferCode.SETTLEMENT_ORDER.code());
        pair.setFlags(TransferFlags.LINKED);

        pair.add();
        pair.setId(UInt128.asBytes(TransferIds.settlement(this.ledger, current, wallet).id()));
        pair.setDebitAccountId(payable ? settled : hub);
        pair.setCreditAccountId(payable ? hub : settled);
        pair.setLedger(this.ledger);
        pair.setAmount(Amounts.toUnits(posting.amount()));
        pair.setCode(code.code());
        pair.setUserData128(posting.previous().settlementWindowId().getId(), current.getId());
        pair.setUserData64(wallet.getId());

        return pair;
    }
}
