package org.mojave.core.wallet.contract.command.position;

import com.fasterxml.jackson.annotation.JsonCreator;
import org.mojave.component.misc.ddd.LongId;

public final class CutoffId extends LongId {

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public CutoffId(final long id) {

        super(id);

        if (id <= 0) {
            throw new IllegalArgumentException("Cutoff ID must be positive.");
        }
    }
}
