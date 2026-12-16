package org.mojave.core.wallet.intercom.replier;

import org.mojave.component.misc.handy.EnvOrProperty;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.domain.repository.WalletRepository;
import org.mojave.core.wallet.engine.mysql.MySqlWalletOperationEngine;
import org.mojave.core.wallet.engine.tigerbeetle.TigerBeetleWalletOperationEngine;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.ObjectMapper;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.Objects;

public class WalletIntercomReplierDependencies
    implements WalletIntercomReplierConfiguration.RequiredDependencies {

    private final WalletOperationEngine walletOperationEngine;

    public WalletIntercomReplierDependencies(final WalletRepository walletRepository,
                                             final ObjectMapper objectMapper) {

        Objects.requireNonNull(walletRepository);
        Objects.requireNonNull(objectMapper);

        final var engine = EnvOrProperty.get("WALLET_OPERATION_ENGINE");

        if ("mysql".equals(engine)) {

            this.walletOperationEngine = new MySqlWalletOperationEngine(
                new MySqlWalletOperationEngine.WalletDbSettings(
                    new MySqlWalletOperationEngine.WalletDbSettings.Connection(
                        EnvOrProperty.get("MYSQL_WALLET_DB_URL"),
                        EnvOrProperty.get("MYSQL_WALLET_DB_USER"),
                        EnvOrProperty.get("MYSQL_WALLET_DB_PASSWORD"),
                        Long.parseLong(EnvOrProperty.get("MYSQL_WALLET_DB_CONNECTION_TIMEOUT")),
                        Long.parseLong(EnvOrProperty.get("MYSQL_WALLET_DB_VALIDATION_TIMEOUT")),
                        Long.parseLong(EnvOrProperty.get("MYSQL_WALLET_DB_MAX_LIFETIME_TIMEOUT")),
                        Long.parseLong(EnvOrProperty.get("MYSQL_WALLET_DB_IDLE_TIMEOUT")),
                        Long.parseLong(EnvOrProperty.get("MYSQL_WALLET_DB_KEEPALIVE_TIMEOUT"))),
                    new MySqlWalletOperationEngine.WalletDbSettings.Pool(
                        "wallet-engine",
                        Integer.parseInt(EnvOrProperty.get("MYSQL_WALLET_DB_MIN_POOL_SIZE")),
                        Integer.parseInt(EnvOrProperty.get("MYSQL_WALLET_DB_MAX_POOL_SIZE")))));
        } else if ("tigerbeetle".equals(engine)) {

            final var replicaAddresses = Arrays
                                             .stream(EnvOrProperty
                                                         .get(
                                                             "TIGERBEETLE_WALLET_REPLICA_ADDRESSES")
                                                         .trim()
                                                         .split(",", -1))
                                             .map(String::trim)
                                             .toList();

            this.walletOperationEngine = new TigerBeetleWalletOperationEngine(
                new TigerBeetleWalletOperationEngine.WalletDbSettings(
                    new BigInteger(EnvOrProperty.get("TIGERBEETLE_WALLET_CLUSTER_ID").trim()),
                    replicaAddresses,
                    Integer.parseInt(EnvOrProperty.get("TIGERBEETLE_WALLET_LEDGER").trim())));
        } else {
            throw new IllegalArgumentException(
                "WALLET_OPERATION_ENGINE must be mysql or tigerbeetle.");
        }
    }

    @Bean
    @Override
    public WalletOperationEngine walletOperationEngine() {

        return this.walletOperationEngine;
    }

}
