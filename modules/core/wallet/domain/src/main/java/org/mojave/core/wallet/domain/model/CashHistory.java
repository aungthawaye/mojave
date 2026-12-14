package org.mojave.core.wallet.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JavaType;
import org.hibernate.annotations.JdbcTypeCode;
import org.mojave.component.jpa.JpaEntity;
import org.mojave.component.jpa.JpaInstantConverter;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;
import org.mojave.core.wallet.domain.component.WalletOperationIdConverter;
import org.mojave.scheme.rule.converter.identifier.wallet.CashHistoryIdJavaType;
import org.mojave.scheme.rule.converter.identifier.wallet.WalletIdJavaType;
import org.mojave.scheme.rule.constant.CurrencyDecimal;
import org.mojave.scheme.rule.enums.wallet.CashAction;
import org.mojave.scheme.rule.identifier.wallet.CashHistoryId;
import org.mojave.scheme.rule.identifier.wallet.WalletId;

import java.math.BigDecimal;
import java.time.Instant;

import static java.sql.Types.BIGINT;

@Getter
@Entity
@Table(
    name = "wlt_cash_history",
    indexes = {
        @Index(name = "wlt_wallet_wlt_cash_history_FK_IDX", columnList = "wallet_id"),
        @Index(name = "wlt_cash_history_01_IDX", columnList = "wallet_operation_id")})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CashHistory extends JpaEntity<CashHistoryId> {

    @Id
    @JavaType(CashHistoryIdJavaType.class)
    @JdbcTypeCode(BIGINT)
    @Column(name = "cash_history_id", nullable = false, updatable = false)
    protected CashHistoryId id;

    @JavaType(WalletIdJavaType.class)
    @JdbcTypeCode(BIGINT)
    @Column(name = "wallet_id", nullable = false, updatable = false)
    protected WalletId walletId;

    @Convert(converter = WalletOperationIdConverter.class)
    @Column(name = "wallet_operation_id", precision = 65, scale = 0, nullable = false, updatable = false)
    protected WalletOperationId walletOperationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", length = 32, nullable = false, updatable = false)
    protected CashAction action;

    @Column(name = "amount", precision = CurrencyDecimal.PRECISION, scale = CurrencyDecimal.SCALE, nullable = false, updatable = false)
    protected BigDecimal amount;

    @Column(name = "previous_balance", precision = CurrencyDecimal.PRECISION, scale = CurrencyDecimal.SCALE, nullable = false, updatable = false)
    protected BigDecimal previousBalance;

    @Column(name = "current_balance", precision = CurrencyDecimal.PRECISION, scale = CurrencyDecimal.SCALE, nullable = false, updatable = false)
    protected BigDecimal currentBalance;

    @Convert(converter = JpaInstantConverter.class)
    @Column(name = "action_at", nullable = false, updatable = false)
    protected Instant actionAt;

    public CashHistory(final CashHistoryId id, final WalletId walletId,
                       final WalletOperationId walletOperationId, final CashAction action,
                       final BigDecimal amount, final BigDecimal previousBalance,
                       final BigDecimal currentBalance, final Instant actionAt) {

        this.id = id;
        this.walletId = walletId;
        this.walletOperationId = walletOperationId;
        this.action = action;
        this.amount = amount;
        this.previousBalance = previousBalance;
        this.currentBalance = currentBalance;
        this.actionAt = actionAt;
    }

    @Override
    public CashHistoryId getId() {

        return this.id;
    }

}
