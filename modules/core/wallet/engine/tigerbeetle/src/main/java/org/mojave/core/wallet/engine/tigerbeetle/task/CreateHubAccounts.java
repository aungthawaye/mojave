package org.mojave.core.wallet.engine.tigerbeetle.task;

import com.tigerbeetle.Client;
import com.tigerbeetle.UInt128;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountCode;
import org.mojave.core.wallet.engine.tigerbeetle.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.task.AccountSet.Entry;

import java.util.List;

public final class CreateHubAccounts {

    private CreateHubAccounts() { }

    public static void execute(final Client client, final int ledger) {

        final var hub = new AccountSet(client, ledger, List.of(
            new Entry(AccountIds.hubCash(ledger), AccountCode.HUB_CASH),
            new Entry(AccountIds.hubSettlement(ledger), AccountCode.HUB_SETTLEMENT)));

        try {

            final var missing = hub.missing();

            if (missing.isEmpty()) {
                return;
            }

            new AccountSet(client, ledger, missing).create(new byte[UInt128.SIZE]);

            if (!hub.missing().isEmpty()) {
                throw new IllegalStateException("Incomplete Hub accounts for ledger " + ledger);
            }
        } catch (final InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException("Interrupted while provisioning Hub accounts.", exception);
        }
    }
}
