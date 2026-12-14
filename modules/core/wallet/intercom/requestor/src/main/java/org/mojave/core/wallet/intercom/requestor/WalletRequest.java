package org.mojave.core.wallet.intercom.requestor;

import io.nats.client.Connection;
import org.mojave.component.misc.error.MojaveErrorResponse;
import org.mojave.component.nats.NatsRequestor;
import org.mojave.core.wallet.contract.exception.WalletExceptionResolver;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;

@Component
public class WalletRequest {

    private final Connection connection;
    private final ObjectMapper mapper;

    public WalletRequest(final Connection connection, final ObjectMapper mapper) {

        this.connection = connection;
        this.mapper = mapper.rebuild().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();
    }

    public <I, O> O send(final String subject, final I input, final Class<O> output) {

        try {

            return NatsRequestor.request(this.connection, subject, input, output, this.mapper);

        } catch (final NatsRequestor.InvocationException exception) {

            if (exception.getDecodedErrorResponse() instanceof MojaveErrorResponse error &&
                WalletExceptionResolver.resolve(error) instanceof RuntimeException failure) {
                throw failure;
            }

            throw new IllegalStateException("Wallet request failed for " + subject, exception);
        }
    }
}
