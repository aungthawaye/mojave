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

package org.mojave.core.accounting.domain.command.ledger;

import org.springframework.validation.annotation.Validated;

import org.mojave.core.accounting.contract.command.ledger.PostAccountingFlowCommand;
import org.mojave.core.accounting.contract.engine.LedgerEngine;
import org.mojave.core.accounting.contract.exception.account.AccountNotActiveException;
import org.mojave.core.accounting.contract.exception.definition.FlowDefinitionNotConfiguredException;
import org.mojave.core.accounting.contract.exception.ledger.DuplicatePostingInLedgerException;
import org.mojave.core.accounting.contract.exception.ledger.InsufficientBalanceInAccountException;
import org.mojave.core.accounting.contract.exception.ledger.OverdraftLimitReachedInAccountException;
import org.mojave.core.accounting.contract.exception.ledger.PostingAccountNotFoundException;
import org.mojave.core.accounting.contract.exception.ledger.RequiredAmountNameNotFoundInTransactionException;
import org.mojave.core.accounting.contract.exception.ledger.RequiredParticipantNotFoundInTransactionException;
import org.mojave.core.accounting.contract.exception.ledger.RestoreFailedInAccountException;
import org.mojave.core.accounting.domain.cache.AccountCache;
import org.mojave.core.accounting.domain.cache.FlowDefinitionCache;
import org.mojave.scheme.rule.enums.ActivationStatus;
import org.mojave.scheme.rule.enums.TerminationStatus;
import org.mojave.scheme.rule.identifier.accounting.AccountId;
import org.mojave.scheme.rule.identifier.accounting.LedgerMovementId;
import org.mojave.component.misc.handy.Snowflake;
import org.mojave.component.misc.logger.ObjectLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Objects;

@Service
@Validated
public class PostAccountingFlowCommandHandler implements PostAccountingFlowCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(
        PostAccountingFlowCommandHandler.class);

    private final AccountCache accountCache;

    private final FlowDefinitionCache flowDefinitionCache;

    private final LedgerEngine ledgerEngine;

    public PostAccountingFlowCommandHandler(AccountCache accountCache,
                                            FlowDefinitionCache flowDefinitionCache,
                                            LedgerEngine ledgerEngine) {

        Objects.requireNonNull(accountCache);
        Objects.requireNonNull(flowDefinitionCache);
        Objects.requireNonNull(ledgerEngine);

        this.accountCache = accountCache;
        this.flowDefinitionCache = flowDefinitionCache;
        this.ledgerEngine = ledgerEngine;
    }

    @Override
    public Output execute(Input input) throws
                                       InsufficientBalanceInAccountException,
                                       OverdraftLimitReachedInAccountException,
                                       DuplicatePostingInLedgerException,
                                       PostingAccountNotFoundException,
                                       RestoreFailedInAccountException {

        LOGGER.info("PostAccountingFlowCommand : input: ({})", ObjectLogger.log(input));

        var transactionId = input.transactionId();
        var flowDefinition = this.flowDefinitionCache.get(input.scenario(), input.currency());

        if (flowDefinition == null) {

            throw new FlowDefinitionNotConfiguredException(input.scenario(), input.currency());
        }

        if (flowDefinition.activationStatus() != ActivationStatus.ACTIVE ||
                flowDefinition.terminationStatus() != TerminationStatus.ALIVE) {

            throw new FlowDefinitionNotConfiguredException(input.scenario(), input.currency());
        }

        var requests = new ArrayList<LedgerEngine.Request>();

        var lines = flowDefinition.flowDefinitionLines();

        for (var flowDefinitionLine : lines) {

            final var amount = input.amounts().get(flowDefinitionLine.amountName());

            if (amount == null) {

                throw new RequiredAmountNameNotFoundInTransactionException(
                    flowDefinitionLine.amountName(), input.amounts().keySet(), transactionId);
            }

            final var participant = input.participants().get(flowDefinitionLine.participant());

            if (participant == null) {

                throw new RequiredParticipantNotFoundInTransactionException(
                    flowDefinitionLine.participant(), input.participants().keySet(), transactionId);
            }

            final var coaEntryId = flowDefinitionLine.coaEntryId();
            final var accountData = this.accountCache.get(
                coaEntryId, participant, input.currency());

            if (accountData == null) {
                throw new PostingAccountNotFoundException(
                    participant, coaEntryId, input.currency());
            }

            final AccountId accountId = accountData.accountId();

            if (accountData.activationStatus() != ActivationStatus.ACTIVE) {
                throw new AccountNotActiveException(accountData.code());
            }

            var request = new LedgerEngine.Request(
                new LedgerMovementId(Snowflake.get().nextId()), flowDefinitionLine.step(), accountId,
                flowDefinitionLine.side(), input.currency(), amount, flowDefinition.scenario(),
                flowDefinition.flowDefinitionId(), flowDefinitionLine.flowDefinitionLineId());

            requests.add(request);
        }

        try {

            final var movements = new ArrayList<Output.Movement>();

            this.ledgerEngine
                .postAccountingFlow(
                    requests, input.transactionId(), input.transactionAt(),
                    input.scenario())
                .forEach(movement -> {

                    var accountData = this.accountCache.get(movement.accountId());

                    movements.add(new Output.Movement(
                        movement.ledgerMovementId(), movement.accountId(), accountData.ownerId(),
                        accountData.coaEntryId(), movement.side(), movement.currency(),
                        movement.amount(),
                        new Output.DrCr(movement.oldDrCr().debits(), movement.oldDrCr().credits()),
                        new Output.DrCr(movement.newDrCr().debits(), movement.newDrCr().credits()),
                        movement.movementStage(), movement.movementResult(), movement.createdAt()));
                });

            var output = new Output(
                input.transactionId(), input.transactionAt(), input.scenario(),
                flowDefinition.flowDefinitionId(), movements);

            LOGGER.info("PostAccountingFlowCommand : output: ({})", ObjectLogger.log(output));

            return output;

        } catch (LedgerEngine.InsufficientBalanceException e) {

            LOGGER.error("Error:", e);

            var accountData = this.accountCache.get(e.getAccountId());

            throw new InsufficientBalanceInAccountException(
                accountData.code(), e.getSide(),
                e.getAmount(), e.getDrCr().debits(), e.getDrCr().credits(), input.transactionId());

        } catch (LedgerEngine.OverdraftExceededException e) {

            LOGGER.error("Error:", e);

            var accountData = this.accountCache.get(e.getAccountId());

            throw new OverdraftLimitReachedInAccountException(
                accountData.code(), e.getSide(),
                e.getAmount(), e.getDrCr().debits(), e.getDrCr().credits(), input.transactionId());

        } catch (LedgerEngine.RestoreFailedException e) {

            LOGGER.error("Error:", e);

            var accountData = this.accountCache.get(e.getAccountId());

            throw new RestoreFailedInAccountException(
                accountData.code(), e.getSide(),
                e.getAmount(), e.getDrCr().debits(), e.getDrCr().credits(), input.transactionId());

        } catch (LedgerEngine.DuplicatePostingException e) {

            LOGGER.error("Error:", e);

            var accountData = this.accountCache.get(e.getAccountId());

            throw new DuplicatePostingInLedgerException(
                accountData.code(), e.getSide(), input.transactionId());
        }
    }

}
