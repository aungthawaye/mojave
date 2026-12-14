package org.mojave.core.wallet.engine.tigerbeetle.task;

import com.tigerbeetle.Client;
import com.tigerbeetle.CreateTransferStatus;
import com.tigerbeetle.TransferBatch;
import com.tigerbeetle.UInt128;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CashReceipt;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.engine.tigerbeetle.transfer.TransferCode;

import java.math.BigInteger;

record CashTransfer(Client client, int ledger, BigInteger debit, BigInteger credit,
                    BigInteger units, TransferCode code, byte[] metadata) {

    record Result(CreateTransferStatus status, long timestamp) { }

    Result post(final WalletOperationId operation) {

        final var batch = new TransferBatch(1);
        batch.add();
        batch.setId(UInt128.asBytes(operation.id()));
        batch.setLedger(this.ledger);
        batch.setDebitAccountId(UInt128.asBytes(this.debit));
        batch.setCreditAccountId(UInt128.asBytes(this.credit));
        batch.setAmount(this.units);
        batch.setCode(this.code.code());
        batch.setUserData128(this.metadata);

        try {

            final var result = this.client.createTransfers(batch);

            if (!result.next()) {
                throw new IllegalStateException("Missing result for cash operation " + operation.id());
            }

            return new Result(result.getStatus(), result.getTimestamp());
        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Unknown outcome for cash operation " + operation.id(), exception);
        }
    }

    CashReceipt receipt(final WalletOperationId operation, final long timestamp) {

        final var deposit = this.code == TransferCode.DEPOSIT_CASH;

        return CashReceiptReader.read(this.client, operation, timestamp,
            deposit ? this.credit : this.debit, deposit, this.units);
    }
}
