package org.mojave.core.wallet.engine.tigerbeetle.ledger;

import org.mojave.core.wallet.engine.tigerbeetle.ledger.account.Account;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.account.AccountCode;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.account.AccountIds;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.functions.AccountFunction;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.functions.AccountFunction.AccountReceipt;

public final class Hub {

    private final Ledger ledger;
    private final Account cash;

    Hub(final Ledger ledger) {

        this.ledger = ledger;
        this.cash = new Account(AccountIds.hubCash(this.ledger.id()), AccountCode.HUB_CASH);
    }

    public Account cash() {

        return this.cash;
    }

    public Ledger ledger() {

        return this.ledger;
    }

    public AccountReceipt initialize() {

        return AccountFunction.initializeHub(this);
    }
}
