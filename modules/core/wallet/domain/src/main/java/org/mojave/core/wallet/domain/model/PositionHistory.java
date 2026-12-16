package org.mojave.core.wallet.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JavaType;
import org.hibernate.annotations.JdbcTypeCode;
import org.mojave.component.jpa.JpaEntity;
import org.mojave.core.wallet.contract.engine.WalletAmount;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.CommittedTransfer;
import org.mojave.scheme.rule.constant.CurrencyDecimal;
import org.mojave.scheme.rule.converter.identifier.wallet.WalletIdJavaType;
import org.mojave.scheme.rule.converter.identifier.wallet.EngineOperationIdJavaType;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.wallet.EngineOperationId;
import static java.sql.Types.BIGINT;
import static java.sql.Types.DECIMAL;

@Getter
@Entity
@Table(
    name = "wlt_position_history",
    indexes = {
        @Index(name = "wlt_wallet_wlt_position_history_source_FK_IDX", columnList = "source_wallet_id"),
        @Index(name = "wlt_wallet_wlt_position_history_destination_FK_IDX", columnList = "destination_wallet_id")})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PositionHistory extends JpaEntity<EngineOperationId> {

    @Id
    @JavaType(EngineOperationIdJavaType.class)
    @JdbcTypeCode(DECIMAL)
    @Column(name = "reservation_id", precision = 65, scale = 0, nullable = false, updatable = false)
    protected EngineOperationId id;

    @JavaType(WalletIdJavaType.class)
    @JdbcTypeCode(BIGINT)
    @Column(name = "source_wallet_id", nullable = false, updatable = false)
    protected WalletId sourceWalletId;

    @JavaType(WalletIdJavaType.class)
    @JdbcTypeCode(BIGINT)
    @Column(name = "destination_wallet_id", nullable = false, updatable = false)
    protected WalletId destinationWalletId;

    @Column(name = "amount", precision = CurrencyDecimal.PRECISION, scale = CurrencyDecimal.SCALE, nullable = false, updatable = false)
    protected BigDecimal amount;

    @Column(name = "action_second", nullable = false, updatable = false)
    protected long actionSecond;

    @Column(name = "action_nano", nullable = false, updatable = false)
    protected int actionNano;

    public PositionHistory(final CommittedTransfer receipt) {

        this.id = new EngineOperationId(receipt.reservationId().id());
        this.sourceWalletId = receipt.source();
        this.destinationWalletId = receipt.destination();
        this.amount = WalletAmount.normalize(receipt.amount());

        if (this.sourceWalletId.equals(this.destinationWalletId)) {
            throw new IllegalArgumentException("Transfer wallets must differ.");
        }

        this.actionSecond = receipt.actionAt().getEpochSecond();
        this.actionNano = receipt.actionAt().getNano();
    }

    @Override
    public EngineOperationId getId() {

        return this.id;
    }

    public Instant getActionAt() {

        return Instant.ofEpochSecond(this.actionSecond, this.actionNano);
    }

    public BigDecimal changeFor(final WalletId walletId) {

        if (this.sourceWalletId.equals(walletId)) {
            return this.amount.negate();
        }

        if (this.destinationWalletId.equals(walletId)) {
            return this.amount;
        }

        throw new IllegalArgumentException("Wallet is not part of this transfer.");
    }
}
