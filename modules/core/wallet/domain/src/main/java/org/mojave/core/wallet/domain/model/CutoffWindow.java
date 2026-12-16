package org.mojave.core.wallet.domain.model;

import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.mojave.component.jpa.JpaEntity;
import org.mojave.core.wallet.contract.command.position.CutoffId;
import org.mojave.scheme.rule.constant.CurrencyDecimal;
import jakarta.persistence.Convert;
import org.mojave.component.jpa.JpaInstantConverter;

import java.math.BigDecimal;
import java.time.Instant;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CutoffReceipt;
import java.util.Objects;

@Getter
@Entity
@Table(name = "wlt_cutoff_window",
    uniqueConstraints = @UniqueConstraint(name = "wlt_cutoff_window_01_UK", columnNames = "previous_cutoff_id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CutoffWindow extends JpaEntity<CutoffId> {

    @Id
    @Column(name = "cutoff_id")
    private Long cutoffId;

    @Column(name = "previous_cutoff_id", updatable = false)
    private Long previousCutoffId;

    @Column(name = "engine_timestamp", nullable = false, updatable = false)
    private long engineTimestamp;

    @Column(name = "total_payable", precision = CurrencyDecimal.PRECISION, scale = CurrencyDecimal.SCALE, nullable = false, updatable = false)
    private BigDecimal totalPayable;

    @Column(name = "total_receivable", precision = CurrencyDecimal.PRECISION, scale = CurrencyDecimal.SCALE, nullable = false, updatable = false)
    private BigDecimal totalReceivable;

    @Column(name = "wallet_count", nullable = false, updatable = false)
    private int walletCount;

    @Convert(converter = JpaInstantConverter.class)
    @Column(name = "cutoff_at", nullable = false, updatable = false)
    private Instant cutoffAt;

    public CutoffWindow(final CutoffReceipt receipt) {

        this.cutoffId = receipt.cutoffId().getId();
        this.previousCutoffId = receipt.previousCutoffId() == null ? null : receipt.previousCutoffId().getId();
        this.engineTimestamp = receipt.engineTimestamp();
        this.totalPayable = receipt.totalPayable();
        this.totalReceivable = receipt.totalReceivable();
        this.walletCount = receipt.positions().size();
        this.cutoffAt = receipt.cutoffAt();
    }

    public boolean matches(final CutoffReceipt receipt) {

        final var previous = receipt.previousCutoffId() == null ? null : receipt.previousCutoffId().getId();

        return this.cutoffId.equals(receipt.cutoffId().getId()) && Objects.equals(this.previousCutoffId, previous) &&
            this.engineTimestamp == receipt.engineTimestamp() && this.walletCount == receipt.positions().size() &&
            this.cutoffAt.getEpochSecond() == receipt.cutoffAt().getEpochSecond() &&
            this.totalPayable.compareTo(receipt.totalPayable()) == 0 &&
            this.totalReceivable.compareTo(receipt.totalReceivable()) == 0;
    }

    @Override
    public CutoffId getId() {

        return new CutoffId(this.cutoffId);
    }
}
