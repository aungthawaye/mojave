package org.mojave.core.wallet.domain.repository;

import org.mojave.core.wallet.domain.model.PositionHistory;
import org.mojave.scheme.rule.identifier.wallet.EngineOperationId;
import org.springframework.data.jpa.repository.Query;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface PositionHistoryRepository extends JpaRepository<PositionHistory, EngineOperationId> {

    @Query("""
        SELECT p FROM PositionHistory p
        WHERE p.sourceWalletId = :walletId OR p.destinationWalletId = :walletId
        ORDER BY p.actionSecond DESC, p.actionNano DESC, p.id DESC
        """)
    Page<PositionHistory> findByWalletId(WalletId walletId, Pageable pageable);
}
