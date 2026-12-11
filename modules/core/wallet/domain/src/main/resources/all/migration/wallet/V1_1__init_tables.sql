-- ml_wallet.wlt_wallet definition

CREATE TABLE `wlt_wallet`
(
    `wallet_id`       bigint      NOT NULL,
    `wallet_owner_id` bigint      NOT NULL,
    `currency`        varchar(3)  NOT NULL,
    `scenario`        varchar(64) NOT NULL,
    `name`            varchar(64) NOT NULL,
    `created_at`      bigint DEFAULT NULL,
    `rec_created_at`  bigint DEFAULT NULL,
    `rec_updated_at`  bigint DEFAULT NULL,
    `rec_version`     int    DEFAULT NULL,
    PRIMARY KEY (`wallet_id`),
    UNIQUE KEY `wlt_wallet_01_UK` (`wallet_owner_id`, `currency`, `scenario`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE `wlt_cash_history`
(
    `cash_history_id`     bigint         NOT NULL,
    `wallet_id`           bigint         NOT NULL,
    `wallet_operation_id` decimal(65, 0) NOT NULL,
    `action`              varchar(32)    NOT NULL,
    `amount`              decimal(34, 4) NOT NULL,
    `previous_balance`    decimal(34, 4) NOT NULL,
    `current_balance`     decimal(34, 4) NOT NULL,
    `action_at`           bigint         NOT NULL,
    `rec_created_at`      bigint DEFAULT NULL,
    `rec_updated_at`      bigint DEFAULT NULL,
    `rec_version`         int    DEFAULT NULL,
    PRIMARY KEY (`cash_history_id`),
    KEY `wlt_wallet_wlt_cash_history_FK_IDX` (`wallet_id`),
    KEY `wlt_cash_history_01_IDX` (`wallet_operation_id`),
    CONSTRAINT `wlt_wallet_wlt_cash_history_FK` FOREIGN KEY (`wallet_id`) REFERENCES `wlt_wallet` (`wallet_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;
