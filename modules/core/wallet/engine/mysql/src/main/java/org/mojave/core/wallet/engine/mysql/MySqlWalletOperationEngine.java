package org.mojave.core.wallet.engine.mysql;

import com.mysql.cj.jdbc.Driver;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.mojave.component.flyway.FlywayMigration;
import org.mojave.core.wallet.contract.engine.WalletOperationEngine;
import org.mojave.core.wallet.engine.mysql.operation.AccountOperationsHandler;
import org.mojave.core.wallet.engine.mysql.operation.LiquidityOperationsHandler;
import org.mojave.core.wallet.engine.mysql.operation.PositionOperationsHandler;
import org.mojave.core.wallet.engine.mysql.operation.SettlementOperationsHandler;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Objects;

public class MySqlWalletOperationEngine implements WalletOperationEngine, AutoCloseable {

    private static final String FLYWAY_WALLET_ENGINE_HISTORY = "flyway_mysql_wallet_engine_history";

    private static final String[] FLYWAY_LOCATIONS = {"classpath:migration/wallet-engine/mysql"};

    private final HikariDataSource dataSource;

    private final AccountOperationsHandler accountOperations;

    private final LiquidityOperationsHandler liquidityOperations;

    private final PositionOperationsHandler positionOperations;

    private final SettlementOperationsHandler settlementOperations;

    public MySqlWalletOperationEngine(final WalletDbSettings settings) {

        Objects.requireNonNull(settings);

        final var flyway = FlywayMigration.configure(new FlywayMigration.Settings(
            settings.connection().url(), settings.connection().username(),
            settings.connection().password(), FLYWAY_WALLET_ENGINE_HISTORY, FLYWAY_LOCATIONS));

        flyway.migrate();

        this.dataSource = new HikariDataSource(buildConfig(
            settings.pool().name(), settings.connection().url(), settings.connection().username(),
            settings.connection().password(), settings.connection().connectionTimeout(),
            settings.connection().validationTimeout(), settings.connection().maxLifetime(),
            settings.connection().idleTimeout(), settings.connection().keepaliveTime(),
            settings.pool().minPool(), settings.pool().maxPool()));

        final var jdbcTemplate = new JdbcTemplate(this.dataSource);

        this.accountOperations = new AccountOperationsHandler(jdbcTemplate);
        this.liquidityOperations = new LiquidityOperationsHandler(jdbcTemplate);
        this.positionOperations = new PositionOperationsHandler(jdbcTemplate);
        this.settlementOperations = new SettlementOperationsHandler(jdbcTemplate, this.positionOperations);
    }

    @Override
    public AccountOperations account() {

        return this.accountOperations;
    }

    @Override
    public PositionOperations position() {

        return this.positionOperations;
    }

    @Override
    public SettlementOperations settlement() {

        return this.settlementOperations;
    }

    @Override
    public LiquidityOperations liquidity() {

        return this.liquidityOperations;
    }

    @Override
    public void close() {

        this.dataSource.close();
    }

    private static HikariConfig buildConfig(final String poolName, final String jdbcUrl,
                                     final String username, final String password,
                                     final long connectionTimeout, final long validationTimeout,
                                     final long maxLifetime, final long idleTimeout,
                                     final long keepaliveTime,
                                     final int minPool, final int maxPool) {

        final var config = new HikariConfig();

        config.setPoolName(poolName);
        config.setJdbcUrl(jdbcUrl);
        config.setUsername(username);
        config.setPassword(password);
        config.setDriverClassName(Driver.class.getName());

        config.addDataSourceProperty("cachePrepStmts", "true");
        config.addDataSourceProperty("prepStmtCacheSize", "500");
        config.addDataSourceProperty("prepStmtCacheSqlLimit", "4096");
        config.addDataSourceProperty("rewriteBatchedStatements", "true");
        config.addDataSourceProperty("cacheResultSetMetadata", "true");
        config.addDataSourceProperty("cacheServerConfiguration", "true");
        config.addDataSourceProperty("useLocalSessionState", "true");
        config.addDataSourceProperty("elideSetAutoCommits", "true");
        config.addDataSourceProperty("maintainTimeStats", "false");
        config.addDataSourceProperty("useServerPrepStmts", "true");
        config.addDataSourceProperty("callableStmtCacheSize", "100");
        config.addDataSourceProperty("useResetSession", "true");

        config.setMaximumPoolSize(maxPool);
        config.setMinimumIdle(minPool);

        config.setConnectionTimeout(connectionTimeout);
        config.setValidationTimeout(validationTimeout);
        config.setAutoCommit(false);

        config.setKeepaliveTime(keepaliveTime);
        config.setIdleTimeout(idleTimeout);
        config.setMaxLifetime(maxLifetime);

        return config;
    }

    public record WalletDbSettings(WalletDbSettings.Connection connection,
                                   WalletDbSettings.Pool pool) {

        public record Connection(String url,
                                 String username,
                                 String password,
                                 long connectionTimeout,
                                 long validationTimeout,
                                 long maxLifetime,
                                 long idleTimeout,
                                 long keepaliveTime) { }

        public record Pool(String name, int minPool, int maxPool) { }

    }

}
