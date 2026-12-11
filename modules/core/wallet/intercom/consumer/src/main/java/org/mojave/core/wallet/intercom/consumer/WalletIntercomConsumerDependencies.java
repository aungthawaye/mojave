package org.mojave.core.wallet.intercom.consumer;

import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.domain.cache.WalletCache;
import org.mojave.core.wallet.domain.cache.strategy.timer.WalletTimerCache;
import org.mojave.core.wallet.domain.repository.WalletRepository;
import org.mojave.core.wallet.engine.mysql.MySqlWalletOperationEngine;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.ObjectMapper;

import java.util.Objects;

public class WalletIntercomConsumerDependencies
    implements WalletIntercomConsumerConfiguration.RequiredDependencies {

    private final WalletOperationEngine walletOperationEngine;

    public WalletIntercomConsumerDependencies(final WalletRepository walletRepository,
                                              final ObjectMapper objectMapper) {

        Objects.requireNonNull(walletRepository);
        Objects.requireNonNull(objectMapper);

        this.walletOperationEngine = new MySqlWalletOperationEngine(
            new MySqlWalletOperationEngine.WalletDbSettings(
                new MySqlWalletOperationEngine.WalletDbSettings.Connection(
                    System.getenv("MYSQL_WALLET_DB_URL"),
                    System.getenv("MYSQL_WALLET_DB_USER"),
                    System.getenv("MYSQL_WALLET_DB_PASSWORD"),
                    Long.parseLong(System.getenv("MYSQL_WALLET_DB_CONNECTION_TIMEOUT")),
                    Long.parseLong(System.getenv("MYSQL_WALLET_DB_VALIDATION_TIMEOUT")),
                    Long.parseLong(System.getenv("MYSQL_WALLET_DB_MAX_LIFETIME_TIMEOUT")),
                    Long.parseLong(System.getenv("MYSQL_WALLET_DB_IDLE_TIMEOUT")),
                    Long.parseLong(System.getenv("MYSQL_WALLET_DB_KEEPALIVE_TIMEOUT"))),
                new MySqlWalletOperationEngine.WalletDbSettings.Pool(
                    "wallet-engine",
                    Integer.parseInt(System.getenv("MYSQL_WALLET_DB_MIN_POOL_SIZE")),
                    Integer.parseInt(System.getenv("MYSQL_WALLET_DB_MAX_POOL_SIZE")))));

    }

    @Bean
    @Override
    public WalletOperationEngine walletOperationEngine() {

        return this.walletOperationEngine;
    }
}
