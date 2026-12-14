package org.mojave.core.wallet.domain.repository;

import org.mojave.core.wallet.domain.model.WalletSettlement;
import org.mojave.scheme.rule.identifier.wallet.WalletUpdateId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface WalletSettlementRepository extends JpaRepository<WalletSettlement, WalletUpdateId> {

    Optional<WalletSettlement> findByWalletIdAndCurrentWindowId(WalletId walletId, SettlementWindowId currentWindowId);
}
