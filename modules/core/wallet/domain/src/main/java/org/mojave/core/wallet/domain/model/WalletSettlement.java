package org.mojave.core.wallet.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JavaType;
import org.hibernate.annotations.JdbcTypeCode;
import org.mojave.component.jpa.JpaEntity;
import org.mojave.core.wallet.contract.engine.WalletAmount;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementDirection;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementReceipt;
import org.mojave.scheme.rule.constant.CurrencyDecimal;
import org.mojave.scheme.rule.converter.identifier.settlement.SettlementWindowIdJavaType;
import org.mojave.scheme.rule.converter.identifier.wallet.WalletIdJavaType;
import org.mojave.scheme.rule.converter.identifier.wallet.WalletUpdateIdJavaType;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.wallet.WalletUpdateId;
import static java.sql.Types.BIGINT;
import static java.sql.Types.DECIMAL;

@Getter
@Entity
@Table(
    name = "wlt_settlement",
    indexes = {
        @Index(name = "wlt_settlement_cutoff_wlt_settlement_previous_FK_IDX", columnList = "previous_window_id"),
        @Index(name = "wlt_settlement_cutoff_wlt_settlement_current_FK_IDX", columnList = "current_window_id"),
        @Index(name = "wlt_wallet_wlt_settlement_FK_IDX", columnList = "wallet_id")},
    uniqueConstraints = {
        @UniqueConstraint(name = "wlt_settlement_01_UK", columnNames = {"wallet_id", "current_window_id"})})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WalletSettlement extends JpaEntity<WalletUpdateId> {

    @Id
    @JavaType(WalletUpdateIdJavaType.class)
    @JdbcTypeCode(DECIMAL)
    @Column(name = "wallet_operation_id", precision = 65, scale = 0, nullable = false, updatable = false)
    protected WalletUpdateId id;

    @JavaType(WalletIdJavaType.class)
    @JdbcTypeCode(BIGINT)
    @Column(name = "wallet_id", nullable = false, updatable = false)
    protected WalletId walletId;

    @JavaType(SettlementWindowIdJavaType.class)
    @JdbcTypeCode(BIGINT)
    @Column(name = "previous_window_id", nullable = false, updatable = false)
    protected SettlementWindowId previousWindowId;

    @JavaType(SettlementWindowIdJavaType.class)
    @JdbcTypeCode(BIGINT)
    @Column(name = "current_window_id", nullable = false, updatable = false)
    protected SettlementWindowId currentWindowId;

    @Enumerated(EnumType.STRING)
    @Column(name = "direction", length = 16, nullable = false, updatable = false)
    protected SettlementDirection direction;

    @Column(name = "amount", precision = CurrencyDecimal.PRECISION, scale = CurrencyDecimal.SCALE, nullable = false, updatable = false)
    protected BigDecimal amount;

    @Column(name = "previous_settled_position", precision = CurrencyDecimal.PRECISION, scale = CurrencyDecimal.SCALE, nullable = false, updatable = false)
    protected BigDecimal previousSettledPosition;

    @Column(name = "current_settled_position", precision = CurrencyDecimal.PRECISION, scale = CurrencyDecimal.SCALE, nullable = false, updatable = false)
    protected BigDecimal currentSettledPosition;

    @Column(name = "engine_timestamp", nullable = false, updatable = false)
    protected long engineTimestamp;

    @Column(name = "action_second", nullable = false, updatable = false)
    protected long actionSecond;

    @Column(name = "action_nano", nullable = false, updatable = false)
    protected int actionNano;

    public WalletSettlement(final SettlementReceipt receipt) {

        this.id = new WalletUpdateId(receipt.walletOperationId().id());
        this.walletId = receipt.walletId();
        this.previousWindowId = receipt.previousWindowId();
        this.currentWindowId = receipt.currentWindowId();
        this.direction = Objects.requireNonNull(receipt.direction());
        this.amount = WalletAmount.normalize(receipt.amount());
        this.previousSettledPosition = receipt.previousSettledPosition();
        this.currentSettledPosition = receipt.currentSettledPosition();
        this.engineTimestamp = receipt.timestamp();

        final var offset = this.direction == SettlementDirection.PAYABLE ? this.amount : this.amount.negate();

        if (this.previousWindowId.equals(this.currentWindowId) ||
            this.previousSettledPosition.add(offset).compareTo(this.currentSettledPosition) != 0) {
            throw new IllegalArgumentException("Inconsistent settlement receipt.");
        }

        this.actionSecond = receipt.actionAt().getEpochSecond();
        this.actionNano = receipt.actionAt().getNano();
    }

    @Override
    public WalletUpdateId getId() {

        return this.id;
    }

    public Instant getActionAt() {

        return Instant.ofEpochSecond(this.actionSecond, this.actionNano);
    }
}
