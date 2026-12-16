package org.mojave.core.wallet.intercom.replier.command.transfer;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.stereotype.Component;

@Component
public final class TransferCommandExecutor implements AutoCloseable {

    private final SimpleAsyncTaskExecutor executor = new SimpleAsyncTaskExecutor("wallet-transfer-");

    public TransferCommandExecutor(@Value("${wallet.transfer.concurrency:32}") final int concurrency) {

        if (concurrency < 1) {
            throw new IllegalArgumentException("Wallet transfer concurrency must be positive.");
        }

        this.executor.setVirtualThreads(true);
        this.executor.setConcurrencyLimit(concurrency);
        this.executor.setTaskTerminationTimeout(30_000);
    }

    public void execute(final Runnable command) {

        // Apply backpressure on the NATS dispatcher when all permits are in use.
        this.executor.execute(command);
    }

    @Override
    public void close() {

        this.executor.close();
    }

}
