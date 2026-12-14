package org.mojave.core.wallet.engine.tigerbeetle.task;

import com.tigerbeetle.Client;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.DuplicateWalletIdException;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountCode;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.task.AccountSet.Entry;
import org.mojave.core.wallet.engine.tigerbeetle.support.UserData;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.util.List;

public record CreateWallet(Client client, int ledger) {

    public long execute(final WalletId walletId, final String userData1,
                        final String userData2, final String userData3) throws DuplicateWalletIdException {

        final var wallet = new AccountSet(this.client, this.ledger, List.of(
            new Entry(AccountIds.cash(walletId, this.ledger), AccountCode.CASH),
            new Entry(AccountIds.liquidity(walletId, this.ledger), AccountCode.LIQUIDITY),
            new Entry(AccountIds.position(walletId, this.ledger), AccountCode.POSITION),
            new Entry(AccountIds.settledPosition(walletId, this.ledger), AccountCode.SETTLED_POSITION)));

        try {

            final var timestamp = wallet.create(UserData.fingerprint(userData1, userData2, userData3));

            if (timestamp.isPresent()) {
                return timestamp.getAsLong();
            }

            if (!wallet.missing().isEmpty()) {
                throw new IllegalStateException("Incomplete account set for wallet " + walletId.getId());
            }

            throw new DuplicateWalletIdException();
        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Interrupted while creating wallet " + walletId.getId(), exception);
        }
    }
}
