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

package org.mojave.core.wallet.contract.data;

import org.mojave.scheme.rule.enums.Currency;
import org.mojave.scheme.rule.enums.wallet.WalletLifecycle;
import org.mojave.scheme.rule.identifier.wallet.WalletId;
import org.mojave.scheme.rule.identifier.wallet.WalletOwnerId;

import java.time.Instant;
import java.util.Objects;

public record WalletData(WalletId walletId,
                         WalletOwnerId walletOwnerId,
                         Currency currency,
                         String tag,
                         String name,
                         WalletLifecycle lifecycle,
                         Instant createdAt) {

    @Override
    public boolean equals(final Object o) {

        if (!(o instanceof WalletData balanceData)) {
            return false;
        }
        return Objects.equals(walletId, balanceData.walletId);
    }

    @Override
    public int hashCode() {

        return Objects.hashCode(walletId);
    }

}
