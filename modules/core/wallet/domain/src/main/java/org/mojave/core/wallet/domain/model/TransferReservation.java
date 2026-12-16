package org.mojave.core.wallet.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.Objects;
import java.time.Instant;
import org.mojave.component.misc.constraint.StringSizeConstraints;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.ReservedTransfer;
import org.mojave.scheme.rule.enums.Currency;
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
import org.mojave.core.wallet.domain.component.TransferReservationIdJavaType;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import static java.sql.Types.BIGINT;
import static java.sql.Types.DECIMAL;

@Getter
@Entity
@Table(
    name = "wlt_transfer_reservation",
    indexes = {
        @Index(name = "wlt_transfer_reservation_01_IDX", columnList = "status,retry_at,reservation_id"),
        @Index(name = "wlt_wallet_wlt_transfer_reservation_source_FK_IDX", columnList = "source_wallet_id"),
        @Index(name = "wlt_wallet_wlt_transfer_reservation_destination_FK_IDX", columnList = "destination_wallet_id")})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TransferReservation extends JpaEntity<TransferReservationId> {

    @Id
    @JavaType(TransferReservationIdJavaType.class)
    @JdbcTypeCode(DECIMAL)
    @Column(name = "reservation_id", precision = 65, scale = 0, nullable = false, updatable = false)
    protected TransferReservationId id;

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

    @Enumerated(EnumType.STRING)
    @Column(name = "currency", length = StringSizeConstraints.MAX_CURRENCY_LENGTH, nullable = false, updatable = false)
    protected Currency currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 16, nullable = false)
    protected Status status;

    @Column(name = "retry_at")
    private Long retryAt;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    public TransferReservation(final ReservedTransfer transfer, final Currency currency) {

        this.id = new TransferReservationId(transfer.reservationId().id());
        this.sourceWalletId = transfer.source();
        this.destinationWalletId = transfer.destination();
        this.amount = WalletAmount.normalize(transfer.amount());
        this.currency = Objects.requireNonNull(currency);
        this.status = Status.REQUESTED;
    }

    @Override
    public TransferReservationId getId() {

        return this.id;
    }

    public void confirm() {

        this.requireRequested();
        this.status = Status.RESERVED;
    }

    public void reject() {

        this.requireRequested();
        this.status = Status.REJECTED;
    }

    private void requireRequested() {

        if (this.status != Status.REQUESTED) {
            throw new IllegalStateException("Reservation already resolved " + this.id);
        }
    }

    public ReservedTransfer transfer() {

        return new ReservedTransfer(
            this.id.toOperationId(), this.sourceWalletId, this.destinationWalletId, this.amount);
    }

    public void beginCommit(final Instant now) {

        if (this.status != Status.RESERVED) {
            throw new IllegalStateException("Reservation is not ready for commitment " + this.id);
        }

        this.status = Status.COMMITTING;
        this.retryAt = now.plusSeconds(30).getEpochSecond();
    }

    public void scheduleRetry(final Instant now) {

        if (this.status != Status.COMMITTING) {
            throw new IllegalStateException("No commitment pending for " + this.id);
        }

        final var delay = Math.min(3600L, 60L << Math.min(this.attempts, 6));

        this.retryAt = now.plusSeconds(delay).getEpochSecond();
        this.attempts++;
    }

    public void commit(final CommittedTransfer receipt) {

        if (this.status == Status.REJECTED || !this.id.toOperationId().equals(receipt.reservationId()) ||
            !this.sourceWalletId.equals(receipt.source()) || !this.destinationWalletId.equals(receipt.destination()) ||
            this.amount.compareTo(receipt.amount()) != 0) {
            throw new IllegalStateException("Conflicting commitment for reservation " + this.id);
        }

        this.status = Status.COMMITTED;
        this.retryAt = null;
    }

    public enum Status {
        REQUESTED, RESERVED, REJECTED, COMMITTING, COMMITTED
    }
}
