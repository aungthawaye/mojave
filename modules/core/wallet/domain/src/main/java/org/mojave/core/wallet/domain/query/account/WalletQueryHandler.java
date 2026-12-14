/*-
 * ===
 * Mojave
 * ---
 * Copyright (C) 2025 Open Source
 * ---
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * ===
 */

package org.mojave.core.wallet.domain.query.account;

import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.wallet.WalletOwnerId;
import org.mojave.component.jpa.routing.annotation.Read;
import org.mojave.core.wallet.contract.data.WalletData;
import org.mojave.core.wallet.contract.exception.WalletIdNotFoundException;
import org.mojave.core.wallet.contract.exception.WalletNotFoundByCriteriaException;
import org.mojave.core.wallet.contract.query.account.WalletQuery;
import org.mojave.core.wallet.domain.model.Wallet;
import org.mojave.core.wallet.domain.repository.WalletRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Service
public class WalletQueryHandler implements WalletQuery {

    private final WalletRepository walletRepository;

    public WalletQueryHandler(final WalletRepository walletRepository) {

        Objects.requireNonNull(walletRepository);

        this.walletRepository = walletRepository;
    }

    @Transactional(readOnly = true)
    @Read
    @Override
    public WalletData get(final WalletId walletId) {

        return this.walletRepository
                   .findById(walletId)
                   .orElseThrow(() -> new WalletIdNotFoundException(walletId))
                   .convert();
    }

    @Transactional(readOnly = true)
    @Read
    @Override
    public WalletData get(final WalletOwnerId ownerId,
                          final Currency currency,
                          final String tag) {

        final var spec = WalletRepository.Filters
                             .withOwnerId(ownerId)
                             .and(WalletRepository.Filters.withCurrency(currency))
                             .and(WalletRepository.Filters.withTag(tag));

        return this.walletRepository.findOne(spec)
                   .orElseThrow(() -> new WalletNotFoundByCriteriaException(ownerId, currency, tag))
                   .convert();
    }

    @Transactional(readOnly = true)
    @Read
    @Override
    public List<WalletData> get(final WalletOwnerId ownerId) {

        final var spec = WalletRepository.Filters.withOwnerId(ownerId);

        return this.walletRepository.findAll(spec).stream().map(Wallet::convert).toList();
    }

    @Transactional(readOnly = true)
    @Read
    @Override
    public List<WalletData> get(final WalletOwnerId ownerId, final Currency currency) {

        final var spec = WalletRepository.Filters
                             .withOwnerId(ownerId)
                             .and(WalletRepository.Filters.withCurrency(currency));

        return this.walletRepository.findAll(spec).stream().map(Wallet::convert).toList();
    }

    @Transactional(readOnly = true)
    @Read
    @Override
    public List<WalletData> getAll() {

        return this.walletRepository.findAll().stream().map(Wallet::convert).toList();
    }

}
