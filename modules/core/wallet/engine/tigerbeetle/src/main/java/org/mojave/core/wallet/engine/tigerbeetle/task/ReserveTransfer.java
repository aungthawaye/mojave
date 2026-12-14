package org.mojave.core.wallet.engine.tigerbeetle.task;

import com.tigerbeetle.Client;
import com.tigerbeetle.TransferBatch;
import com.tigerbeetle.TransferFlags;
import com.tigerbeetle.UInt128;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InsufficientLiquidityException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletIdNotFoundException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.support.Amounts;
import org.mojave.core.wallet.engine.tigerbeetle.support.UserData;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferCode;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferIds;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;

public record ReserveTransfer(Client client, int ledger) {

    public WalletOperationId execute(final WalletId source, final WalletId destination,
                                     final BigDecimal amount, final String userData1,
                                     final String userData2, final String userData3)
        throws InsufficientLiquidityException, WalletIdNotFoundException {

        if (source.equals(destination)) {
            throw new IllegalArgumentException("Transfer wallets must be distinct.");
        }

        final var units = Amounts.toUnits(amount);
        final var metadata = UserData.fingerprint(userData1, userData2, userData3);
        final var reservation = TransferIds.newReservation();

        final var pair = new TransferBatch(2);
        pair.add();
        pair.setId(UInt128.asBytes(TransferIds.pendingSend(reservation)));
        pair.setLedger(this.ledger);
        pair.setDebitAccountId(UInt128.asBytes(AccountIds.liquidity(source, this.ledger)));
        pair.setCreditAccountId(UInt128.asBytes(AccountIds.position(source, this.ledger)));
        pair.setAmount(units);
        pair.setCode(TransferCode.PAYMENT_SEND.code());
        pair.setUserData128(metadata);
        pair.setFlags(TransferFlags.PENDING | TransferFlags.LINKED);

        pair.add();
        pair.setId(UInt128.asBytes(TransferIds.pendingReceive(reservation)));
        pair.setLedger(this.ledger);
        pair.setDebitAccountId(UInt128.asBytes(AccountIds.position(destination, this.ledger)));
        pair.setCreditAccountId(UInt128.asBytes(AccountIds.liquidity(destination, this.ledger)));
        pair.setAmount(units);
        pair.setCode(TransferCode.PAYMENT_RECEIVE.code());
        pair.setUserData128(metadata);
        pair.setFlags(TransferFlags.PENDING);

        final var status = LinkedPayment.submit(this.client, pair, reservation);

        return switch (status) {
            case Created -> reservation;
            case DebitAccountNotFound, CreditAccountNotFound -> throw new WalletIdNotFoundException();
            case ExceedsCredits -> throw new InsufficientLiquidityException();
            default -> throw new IllegalStateException("Transfer reservation failed with " + status);
        };
    }
}
