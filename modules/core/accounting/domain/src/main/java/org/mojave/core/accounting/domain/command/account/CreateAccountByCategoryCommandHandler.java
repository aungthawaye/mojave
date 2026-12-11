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

package org.mojave.core.accounting.domain.command.account;

import org.springframework.validation.annotation.Validated;

import org.mojave.scheme.rule.enums.accounting.OverdraftMode;
import org.mojave.scheme.rule.type.accounting.AccountCode;
import org.mojave.component.jpa.routing.annotation.Write;
import org.mojave.component.misc.logger.ObjectLogger;
import org.mojave.core.accounting.contract.command.account.CreateAccountCommand;
import org.mojave.core.accounting.contract.command.account.CreateAccountByCategoryCommand;
import org.mojave.core.accounting.domain.repository.CoaEntryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Objects;

@Service
@Validated
public class CreateAccountByCategoryCommandHandler implements CreateAccountByCategoryCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(
        CreateAccountByCategoryCommandHandler.class);

    private final CreateAccountCommand createAccountCommand;

    private final CoaEntryRepository coaEntryRepository;

    public CreateAccountByCategoryCommandHandler(CreateAccountCommand createAccountCommand,
                                                 CoaEntryRepository coaEntryRepository) {

        Objects.requireNonNull(createAccountCommand);
        Objects.requireNonNull(coaEntryRepository);

        this.createAccountCommand = createAccountCommand;
        this.coaEntryRepository = coaEntryRepository;
    }

    @Transactional
    @Write
    @Override
    public Output execute(Input input) {

        LOGGER.info("CreateAccountByCategoryCommand : input: ({})", ObjectLogger.log(input));

        final var entries = this.coaEntryRepository.findAll(
            CoaEntryRepository.Filters.withCategory(input.category()));

        final var accountIds = entries.stream().map(entry -> {

            var generic =
                input.fspCode().value() + "-" + entry.getCode().value() + "-" + input.currency();

            final var code = new AccountCode(generic);

            final var createInput = new CreateAccountCommand.Input(
                entry.getId(), input.ownerId(), input.currency(), code, generic, generic,
                OverdraftMode.LIMITED, BigDecimal.ZERO);

            final var output = this.createAccountCommand.execute(createInput);

            return output.accountId();

        }).toList();

        final var output = new Output(accountIds);

        LOGGER.info("CreateAccountByCategoryCommand : output: ({})", ObjectLogger.log(output));

        return output;
    }

}
