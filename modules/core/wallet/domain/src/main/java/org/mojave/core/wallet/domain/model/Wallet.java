package org.mojave.core.wallet.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JavaType;
import org.hibernate.annotations.JdbcTypeCode;
import org.mojave.component.jpa.JpaEntity;
import org.mojave.component.jpa.JpaInstantConverter;
import org.mojave.component.misc.constraint.StringSizeConstraints;
import org.mojave.component.misc.data.DataConversion;
import org.mojave.core.wallet.contract.data.WalletData;
import org.mojave.core.wallet.contract.exception.WalletNameRequiredException;
import org.mojave.core.wallet.contract.exception.WalletNameTooLongException;
import org.mojave.core.wallet.contract.exception.WalletTagRequiredException;
import org.mojave.core.wallet.contract.exception.WalletTagTooLongException;
import org.mojave.scheme.rule.converter.identifier.wallet.WalletIdJavaType;
import org.mojave.scheme.rule.converter.identifier.wallet.WalletOwnerIdJavaType;
import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.enums.wallet.WalletLifecycle;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.wallet.WalletOwnerId;

import java.time.Instant;

import static java.sql.Types.BIGINT;
import static org.mojave.core.wallet.contract.constant.WalletDefaultTag.DEFAULT_TAG;

@Getter
@Entity
@Table(
    name = "wlt_wallet",
    uniqueConstraints = @UniqueConstraint(
        name = "wlt_wallet_01_UK",
        columnNames = {
            "wallet_owner_id",
            "currency",
            "tag"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Wallet extends JpaEntity<WalletId> implements DataConversion<WalletData> {

    @Id
    @JavaType(WalletIdJavaType.class)
    @JdbcTypeCode(BIGINT)
    @Column(name = "wallet_id")
    protected WalletId id;

    @JavaType(WalletOwnerIdJavaType.class)
    @JdbcTypeCode(BIGINT)
    @Column(name = "wallet_owner_id")
    protected WalletOwnerId walletOwnerId;

    @Column(
        name = "currency",
        length = StringSizeConstraints.MAX_CURRENCY_LENGTH,
        nullable = false,
        updatable = false)
    @Enumerated(EnumType.STRING)
    protected Currency currency;

    @Column(
        name = "tag",
        length = StringSizeConstraints.MAX_NAME_TITLE_LENGTH,
        nullable = false,
        updatable = false)
    protected String tag = DEFAULT_TAG;

    @Column(
        name = "name",
        length = StringSizeConstraints.MAX_NAME_TITLE_LENGTH,
        nullable = false,
        updatable = false)
    protected String name;

    @Column(
        name = "lifecycle",
        length = StringSizeConstraints.MAX_ENUM_LENGTH,
        nullable = false)
    @Enumerated(EnumType.STRING)
    protected WalletLifecycle lifecycle;

    @Column(name = "created_at")
    @Convert(converter = JpaInstantConverter.class)
    protected Instant createdAt;

    public Wallet(final WalletId id, final WalletOwnerId walletOwnerId, final Currency currency,
                  final String tag, final String name) {

        this.id = id;
        this.walletOwnerId = walletOwnerId;
        this.currency = currency;
        this.tag(tag);
        this.name(name);
        this.lifecycle = WalletLifecycle.ACTIVATED;
        this.createdAt = Instant.now();
    }

    public void activate() {

        this.lifecycle = WalletLifecycle.ACTIVATED;
    }

    public void close() {

        this.lifecycle = WalletLifecycle.CLOSED;
    }

    @Override
    public WalletData convert() {

        return new WalletData(
            this.id, this.walletOwnerId, this.currency, this.tag, this.name,
            this.lifecycle, this.createdAt);
    }

    public void deactivate() {

        this.lifecycle = WalletLifecycle.DEACTIVATED;
    }

    @Override
    public WalletId getId() {

        return this.id;
    }

    public Wallet name(final String name) {

        if (name == null || name.isBlank()) {

            throw new WalletNameRequiredException();
        }

        final var value = name.trim();

        if (value.length() > StringSizeConstraints.MAX_NAME_TITLE_LENGTH) {

            throw new WalletNameTooLongException();
        }

        this.name = value;

        return this;
    }

    public void suspend() {

        this.lifecycle = WalletLifecycle.SUSPENDED;
    }

    public Wallet tag(final String tag) {

        if (tag == null || tag.isBlank()) {

            throw new WalletTagRequiredException();
        }

        final var value = tag.trim();

        if (value.length() > StringSizeConstraints.MAX_NAME_TITLE_LENGTH) {

            throw new WalletTagTooLongException();
        }

        this.tag = value;

        return this;
    }

}
