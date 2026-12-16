package org.mojave.core.wallet.domain.model;

import org.mojave.component.misc.ddd.EntityId;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.scheme.rule.identifier.wallet.EngineOperationId;

import java.math.BigInteger;
import java.util.Objects;

public final class TransferReservationId extends EntityId<BigInteger> {

    private final BigInteger id;

    public TransferReservationId(final BigInteger id) {
        this.id = Objects.requireNonNull(id);
    }

    @Override
    public BigInteger getId() {
        return this.id;
    }

    public WalletOperationId toOperationId() {
        return new WalletOperationId(this.id);
    }

    public EngineOperationId toEngineOperationId() {
        return new EngineOperationId(this.id);
    }
}
