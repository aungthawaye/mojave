package org.mojave.core.wallet.domain.component;

import org.mojave.core.wallet.contract.exception.WalletOperationException;

@FunctionalInterface
public interface WalletCall<T> {

    T invoke() throws Exception;

    static <T> T read(final WalletCall<T> call) {

        try {

            return call.invoke();

        } catch (final IllegalArgumentException exception) {
            throw failure(exception);

        } catch (final RuntimeException exception) {
            throw exception;

        } catch (final Exception exception) {
            throw failure(exception);
        }
    }

    private static WalletOperationException failure(final Exception exception) {

        final var reason = exception.getClass().getSimpleName();
        final var failure = new WalletOperationException(reason, exception.getMessage() == null
            ? reason : exception.getMessage());
        failure.initCause(exception);

        return failure;
    }
}
