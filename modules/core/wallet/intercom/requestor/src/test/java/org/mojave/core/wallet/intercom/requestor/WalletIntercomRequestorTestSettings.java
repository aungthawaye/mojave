package org.mojave.core.wallet.intercom.requestor;

import org.mojave.component.nats.NatsConfiguration;
import org.springframework.context.annotation.Bean;

public class WalletIntercomRequestorTestSettings
    implements WalletIntercomRequestorConfiguration.RequiredSettings {

    @Bean
    @Override
    public NatsConfiguration.NatsSettings natsSettings() {

        return new NatsConfiguration.NatsSettings(
            new String[]{System.getProperty("wallet.test.nats.url", "nats://localhost:4222")},
            "wallet-intercom-requestor", null, null, null, 5000, 10, 1000, false);
    }

}
