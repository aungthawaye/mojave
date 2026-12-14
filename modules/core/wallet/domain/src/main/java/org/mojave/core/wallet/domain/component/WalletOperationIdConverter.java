package org.mojave.core.wallet.domain.component;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine.WalletOperationId;

import java.math.BigInteger;

@Converter
public class WalletOperationIdConverter implements AttributeConverter<WalletOperationId, BigInteger> {

    @Override
    public BigInteger convertToDatabaseColumn(final WalletOperationId attribute) {

        return attribute == null ? null : attribute.id();
    }

    @Override
    public WalletOperationId convertToEntityAttribute(final BigInteger dbData) {

        return dbData == null ? null : new WalletOperationId(dbData);
    }

}
