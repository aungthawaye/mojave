package org.mojave.core.wallet.engine.tigerbeetle.operation;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine.AccountOperations;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.DuplicateWalletIdException;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.Ledger;

public final class AccountOperationsHandler implements AccountOperations {

    private final Ledger ledger;

    public AccountOperationsHandler(final Ledger ledger) {

        this.ledger = ledger;
    }

    @Override
    public long create(final WalletId walletId, final String userData1,
                       final String userData2, final String userData3) throws DuplicateWalletIdException {

        final var receipt = this.ledger.wallet(walletId).create(userData1, userData2, userData3);

        return receipt.timestamp();
    }

    @Override
    public long terminate(final WalletId walletId) {

        throw new UnsupportedOperationException("Wallet account termination is not implemented yet.");
    }
}
