package org.mojave.core.wallet.intercom.replier;

import io.nats.client.Connection;
import lombok.RequiredArgsConstructor;
import org.mojave.component.misc.error.MojaveErrorResponse;
import org.mojave.component.nats.Envelope;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.function.Function;

@Component
@RequiredArgsConstructor
public class WalletReply {

    private final Connection connection;
    private final ObjectMapper mapper;

    public <I, O> void subscribe(final String subject, final Class<I> type, final Function<I, O> handler) {

        this.connection.createDispatcher(message -> {

            final var reply = message.getReplyTo();

            if (reply == null || reply.isBlank()) {
                return;
            }

            final var response = this.invoke(message.getData(), type, handler);

            this.connection.publish(reply, this.mapper.writeValueAsBytes(response));
        }).subscribe(subject, "wallet");
    }

    private <I, O> Envelope invoke(final byte[] data, final Class<I> type, final Function<I, O> handler) {

        try {

            final var input = this.mapper.readValue(data, type);
            final var output = handler.apply(input);

            return Envelope.success(this.mapper.valueToTree(output));

        } catch (final Exception exception) {
            return Envelope.failure(this.mapper.valueToTree(MojaveErrorResponse.from(exception)));
        }
    }
}
