package org.mojave.core.wallet.domain.repository;

import org.mojave.core.wallet.domain.model.CashHistory;
import org.mojave.scheme.rule.identifier.wallet.CashHistoryId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

@Repository
public interface CashHistoryRepository
    extends JpaRepository<CashHistory, CashHistoryId>, JpaSpecificationExecutor<CashHistory> {

}
