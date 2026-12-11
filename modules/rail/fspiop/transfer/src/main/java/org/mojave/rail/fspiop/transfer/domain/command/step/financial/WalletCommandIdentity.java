package org.mojave.rail.fspiop.transfer.domain.command.step.financial;

import jakarta.persistence.EntityManager;
import org.mojave.component.jpa.routing.annotation.Write;
import org.mojave.component.misc.handy.Snowflake;
import org.mojave.core.wallet.contract.identifier.CommandId;
import org.mojave.scheme.rule.identifier.transaction.TransactionId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;

/** Allocates each financial command once, before remote IO, including across delivery retries. */
@Service
public class WalletCommandIdentity {

    public enum Purpose { RESERVE, COMMIT, RELEASE }

    private final EntityManager entityManager;

    public WalletCommandIdentity(final EntityManager entityManager) {

        this.entityManager = entityManager;
    }

    @Write
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public CommandId get(final TransactionId transactionId, final Purpose purpose) {

        this.entityManager.createNativeQuery("""
            INSERT INTO tf_wallet_command (transaction_id, purpose, command_id,
                rec_created_at, rec_updated_at, rec_version)
            VALUES (:transaction, :purpose, :id, :now, :now, 0)
            ON DUPLICATE KEY UPDATE transaction_id = transaction_id
            """).setParameter("transaction", transactionId.getId()).setParameter("purpose", purpose.name())
            .setParameter("id", Snowflake.get().nextId())
            .setParameter("now", Instant.now().toEpochMilli()).executeUpdate();

        final var id = (Number) this.entityManager.createNativeQuery("""
            SELECT command_id FROM tf_wallet_command
            WHERE transaction_id = :transaction AND purpose = :purpose
            """).setParameter("transaction", transactionId.getId())
            .setParameter("purpose", purpose.name()).getSingleResult();

        return new CommandId(id.longValue());
    }
}
