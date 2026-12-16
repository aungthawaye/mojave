package org.mojave.core.wallet.domain.model;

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
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Index;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.JavaType;
import org.hibernate.annotations.JdbcTypeCode;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CutoffPositionReceipt;
import org.mojave.scheme.rule.converter.identifier.wallet.WalletIdJavaType;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;
import static java.sql.Types.BIGINT;

@Getter
@Entity
@Table(name = "wlt_cutoff_position",
    uniqueConstraints = @UniqueConstraint(name = "wlt_cutoff_position_01_UK", columnNames = {"cutoff_id", "wallet_id"}),
    indexes = @Index(name = "wlt_wallet_wlt_cutoff_position_FK_IDX", columnList = "wallet_id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CutoffPosition extends JpaEntity<CutoffPositionId> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "cutoff_position_id")
    private Long positionId;

    @Column(name = "cutoff_id", nullable = false, updatable = false)
    private long cutoffId;

    @JavaType(WalletIdJavaType.class)
    @JdbcTypeCode(BIGINT)
    @Column(name = "wallet_id", nullable = false, updatable = false)
    private WalletId walletId;

    @Column(name = "opening_position", precision = CurrencyDecimal.PRECISION, scale = CurrencyDecimal.SCALE, nullable = false, updatable = false)
    private BigDecimal openingPosition;

    @Column(name = "closing_position", precision = CurrencyDecimal.PRECISION, scale = CurrencyDecimal.SCALE, nullable = false, updatable = false)
    private BigDecimal closingPosition;

    @Column(name = "payable", precision = CurrencyDecimal.PRECISION, scale = CurrencyDecimal.SCALE, nullable = false, updatable = false)
    private BigDecimal payable;

    @Column(name = "receivable", precision = CurrencyDecimal.PRECISION, scale = CurrencyDecimal.SCALE, nullable = false, updatable = false)
    private BigDecimal receivable;

    public CutoffPosition(final CutoffId id, final CutoffPositionReceipt receipt) {

        this.cutoffId = id.getId();
        this.walletId = receipt.walletId();
        this.openingPosition = receipt.openingPosition();
        this.closingPosition = receipt.closingPosition();
        this.payable = receipt.payable();
        this.receivable = receipt.receivable();
    }

    public boolean matches(final CutoffPositionReceipt receipt) {

        return this.walletId.equals(receipt.walletId()) &&
            this.openingPosition.compareTo(receipt.openingPosition()) == 0 &&
            this.closingPosition.compareTo(receipt.closingPosition()) == 0 &&
            this.payable.compareTo(receipt.payable()) == 0 &&
            this.receivable.compareTo(receipt.receivable()) == 0;
    }

    @Override
    public CutoffPositionId getId() {

        return this.positionId == null ? null : new CutoffPositionId(this.positionId);
    }
}
