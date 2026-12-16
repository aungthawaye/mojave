package org.mojave.core.wallet.domain.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Modifying;
import org.mojave.core.wallet.domain.model.TransferReservation;
import org.mojave.core.wallet.domain.model.TransferReservationId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import java.time.Instant;
import java.util.List;

import java.util.Optional;

@Repository
public interface TransferReservationRepository extends JpaRepository<TransferReservation, TransferReservationId> {

    @Modifying
    @Query("""
        UPDATE TransferReservation r
        SET r.status = :status, r.recUpdatedAt = :now, r.recVersion = r.recVersion + 1
        WHERE r.id = :id AND r.status = REQUESTED AND r.recVersion = :version
        """)
    int resolveRequest(TransferReservationId id, int version, TransferReservation.Status status, Instant now);

    @Query(value = """
        SELECT * FROM wlt_transfer_reservation
        WHERE status = 'COMMITTING' AND retry_at <= :now
        ORDER BY retry_at, reservation_id LIMIT 50 FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<TransferReservation> claimDue(long now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM TransferReservation r WHERE r.id = :id")
    Optional<TransferReservation> selectForUpdate(TransferReservationId id);
}
