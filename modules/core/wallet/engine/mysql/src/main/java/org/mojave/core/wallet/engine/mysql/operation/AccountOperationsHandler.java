package org.mojave.core.wallet.engine.mysql.operation;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.DuplicateWalletIdException;
import org.mojave.core.wallet.engine.mysql.component.ErrorResolver;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.CallableStatementCallback;
import org.springframework.jdbc.core.JdbcTemplate;

public class AccountOperationsHandler implements WalletOperationEngine.AccountOperations {

    private static final String SQL_CREATE_WALLET = "{call sp_create_wallet(?, ?, ?, ?)}";

    private final JdbcTemplate jdbcTemplate;

    public AccountOperationsHandler(final JdbcTemplate jdbcTemplate) {

        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public long create(final WalletId walletId, final String userData1,
                       final String userData2, final String userData3)
        throws DuplicateWalletIdException {

        try {

            this.jdbcTemplate.execute(
                SQL_CREATE_WALLET, (CallableStatementCallback<Void>) statement -> {

                    statement.setLong(1, walletId.getId());
                    statement.setString(2, userData1);
                    statement.setString(3, userData2);
                    statement.setString(4, userData3);

                    statement.execute();

                    return null;
                });

        } catch (final DataAccessException e) {

            final var error = ErrorResolver.resolve(e);

            if (error.code() == ErrorResolver.Codes.DUPLICATE_WALLET_ID) {
                final var exception = new DuplicateWalletIdException();
                exception.initCause(e);

                throw exception;
            }

            throw e;

        }

        return walletId.getId();
    }

    @Override
    public long terminate(final WalletId walletId) {

        throw new UnsupportedOperationException(
            "Wallet account termination is not implemented yet.");
    }

}
