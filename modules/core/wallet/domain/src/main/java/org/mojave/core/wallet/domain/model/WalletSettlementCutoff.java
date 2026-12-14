package org.mojave.core.wallet.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JavaType;
import org.hibernate.annotations.JdbcTypeCode;
import org.mojave.component.jpa.JpaEntity;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.SettlementCutoff;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.domain.component.WalletOperationIdConverter;
import org.mojave.scheme.rule.converter.identifier.settlement.SettlementWindowIdJavaType;
import org.mojave.scheme.rule.identifier.settlement.SettlementWindowId;
import static java.sql.Types.BIGINT;

@Getter
@Entity
@Table(
    name = "wlt_settlement_cutoff",
    uniqueConstraints = {
        @UniqueConstraint(name = "wlt_settlement_cutoff_01_UK", columnNames = {"wallet_operation_id"})})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WalletSettlementCutoff extends JpaEntity<SettlementWindowId> {

    @Id
    @JavaType(SettlementWindowIdJavaType.class)
    @JdbcTypeCode(BIGINT)
    @Column(name = "window_id", nullable = false, updatable = false)
    protected SettlementWindowId id;

    @Convert(converter = WalletOperationIdConverter.class)
    @Column(name = "wallet_operation_id", precision = 65, scale = 0, nullable = false, updatable = false)
    protected WalletOperationId walletOperationId;

    @Column(name = "engine_timestamp", nullable = false, updatable = false)
    protected long engineTimestamp;

    @Column(name = "action_second", nullable = false, updatable = false)
    protected long actionSecond;

    @Column(name = "action_nano", nullable = false, updatable = false)
    protected int actionNano;

    public WalletSettlementCutoff(final SettlementCutoff receipt) {

        this.id = receipt.settlementWindowId();
        this.walletOperationId = receipt.walletOperationId();
        this.engineTimestamp = receipt.timestamp();

        this.actionSecond = receipt.actionAt().getEpochSecond();
        this.actionNano = receipt.actionAt().getNano();
    }

    @Override
    public SettlementWindowId getId() {

        return this.id;
    }

    public Instant getActionAt() {

        return Instant.ofEpochSecond(this.actionSecond, this.actionNano);
    }
}
