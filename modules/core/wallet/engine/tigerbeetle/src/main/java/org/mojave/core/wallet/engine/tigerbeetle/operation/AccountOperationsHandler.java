package org.mojave.core.wallet.engine.tigerbeetle.operation;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine.AccountOperations;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.DuplicateWalletIdException;
import org.mojave.core.wallet.engine.tigerbeetle.task.CreateWallet;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

public final class AccountOperationsHandler implements AccountOperations {

    private final CreateWallet createWallet;

    public AccountOperationsHandler(final CreateWallet createWallet) {

        this.createWallet = createWallet;
    }

    @Override
    public long create(final WalletId walletId, final String userData1,
                       final String userData2, final String userData3) throws DuplicateWalletIdException {

        return this.createWallet.execute(walletId, userData1, userData2, userData3);
    }

    @Override
    public long terminate(final WalletId walletId) {

        throw new UnsupportedOperationException("Wallet account termination is not implemented yet.");
    }
}
