package org.mojave.core.wallet.engine.tigerbeetle.ledger;

import com.tigerbeetle.Client;
import org.mojave.core.wallet.contract.command.position.CutoffId;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.InvalidReservationException;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.ReservedTransfer;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.functions.LiquidityFunction;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.functions.LiquidityFunction.CommitmentReceipt;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.functions.PositionFunction;
import org.mojave.core.wallet.engine.tigerbeetle.ledger.functions.PositionFunction.CutoffReceipt;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

public final class Ledger {

    private final Client client;
    private final int id;
    private final Hub hub;

    public Ledger(final Client client, final int id) {

        this.client = client;
        this.id = id;
        this.hub = new Hub(this);
    }

    public int id() {

        return this.id;
    }

    public Client client() {

        return this.client;
    }

    public Hub hub() {

        return this.hub;
    }

    public Wallet wallet(final WalletId id) {

        return new Wallet(this, id);
    }

    public CommitmentReceipt commit(final WalletOperationId id) throws InvalidReservationException {

        return LiquidityFunction.commit(this, id);
    }

    public CommitmentReceipt commitReserved(final ReservedTransfer reservation) throws InvalidReservationException {

        return LiquidityFunction.commitReserved(this, reservation);
    }

    public CommitmentReceipt lookupCommittedTransfer(final WalletOperationId id) throws InvalidReservationException {

        return LiquidityFunction.lookupCommittedTransfer(this, id);
    }

    public CutoffReceipt cutoff(final CutoffId id) {

        return PositionFunction.cutoff(this, id);
    }
}
