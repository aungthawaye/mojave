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

package org.mojave.core.wallet.contract.exception;

import lombok.Getter;
import org.mojave.component.misc.exception.ErrorTemplate;
import org.mojave.component.misc.exception.UncheckedDomainException;
import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.wallet.WalletOwnerId;

import java.util.HashMap;
import java.util.Map;

@Getter
public class WalletIdNotFoundException extends UncheckedDomainException {

    public static final String CODE = "WALLET_NOT_FOUND";

    private static final String TEMPLATE = "Wallet does not exist : walletId ({0}).";

    private final WalletId walletId;

    private final WalletOwnerId walletOwnerId;

    private final Currency currency;

    private final String tag;

    public WalletIdNotFoundException(final WalletId walletId) {

        super(new ErrorTemplate(
            CODE, TEMPLATE, new String[]{
            walletId.getId().toString()}));

        this.walletId = walletId;
        this.walletOwnerId = null;
        this.currency = null;
        this.tag = null;
    }

    public static WalletIdNotFoundException from(final Map<String, String> extras) {

        final var walletId = new WalletId(Long.parseLong(extras.get(Keys.WALLET_ID)));

        return new WalletIdNotFoundException(walletId);
    }

    @Override
    public Map<String, String> extras() {

        final var extras = new HashMap<String, String>();

        extras.put(Keys.WALLET_ID, this.walletId.getId().toString());

        return extras;
    }

    public static class Keys {

        public static final String WALLET_ID = "walletId";

    }

}
