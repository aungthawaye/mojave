package org.mojave.core.wallet.domain.repository;

import org.mojave.core.wallet.domain.model.CutoffWindow;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface CutoffWindowRepository extends JpaRepository<CutoffWindow, Long> {

}
