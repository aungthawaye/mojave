package org.mojave.core.wallet.domain.repository;

import org.mojave.core.wallet.domain.model.WalletSettlementCutoff;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface WalletSettlementCutoffRepository extends JpaRepository<WalletSettlementCutoff, SettlementWindowId> {
}
