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

package org.mojave.rail.fspiop.transfer.domain.command.step.financial;

import org.mojave.component.misc.logger.ObjectLogger;
import org.mojave.core.wallet.contract.command.transfer.CommitTransferCommand;
import org.mojave.core.wallet.intercom.producer.command.v2.CommitTransferProducer;
import org.mojave.rail.fspiop.component.error.FspiopErrors;
import org.mojave.rail.fspiop.component.exception.FspiopException;
import org.mojave.rail.fspiop.transfer.contract.command.step.financial.FulfilPositionsStep;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

import java.util.Objects;

@Service
public class FulfilPositionsStepHandler implements FulfilPositionsStep {

    private static final Logger LOGGER = LoggerFactory.getLogger(FulfilPositionsStepHandler.class);

    private final WalletCommandIdentity identities;

    private final CommitTransferProducer commitTransferPublisher;

    public FulfilPositionsStepHandler(final CommitTransferProducer commitTransferPublisher,
                                      final WalletCommandIdentity identities) {

        Objects.requireNonNull(commitTransferPublisher);

        this.identities = identities;
        this.commitTransferPublisher = commitTransferPublisher;
    }

    @Override
    public void execute(final FulfilPositionsStep.Input input)
        throws FspiopException {

        MDC.put("REQ_ID", input.udfTransferId().getId());
        final var startAt = System.nanoTime();

        LOGGER.info("FulfilPositionsStep : input : ({})", ObjectLogger.log(input));

        try {

            final var fulfilPositionsInput = new CommitTransferCommand.Input(
                this.identities.get(input.transactionId(), WalletCommandIdentity.Purpose.COMMIT),
                input.walletReservationId());

            this.commitTransferPublisher.publish(fulfilPositionsInput);

            final var endAt = System.nanoTime();
            LOGGER.info("FulfilPositionsStep : took : {} ms", (endAt - startAt) / 1_000_000);

        } catch (Exception e) {

            LOGGER.error("Error:", e);

            throw new FspiopException(FspiopErrors.GENERIC_SERVER_ERROR, e.getMessage());

        } finally {
            MDC.remove("REQ_ID");
        }
    }

}
