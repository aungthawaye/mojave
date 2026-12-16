package org.mojave.core.wallet.domain.repository;

import org.mojave.core.wallet.domain.model.CutoffPosition;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface CutoffPositionRepository extends JpaRepository<CutoffPosition, Long> {

    List<CutoffPosition> findByCutoffIdOrderByWalletIdAsc(long cutoffId);
}
