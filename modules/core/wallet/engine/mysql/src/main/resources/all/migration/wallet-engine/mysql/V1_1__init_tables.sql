CREATE TABLE `mwe_wallet`
(
    `wallet_id`              bigint         NOT NULL,
    `cash`                   decimal(34, 4) NOT NULL DEFAULT 0,
    `liquidity`              decimal(34, 4) NOT NULL DEFAULT 0,
    `reserved`               decimal(34, 4) NOT NULL DEFAULT 0,
    `position`               decimal(34, 4) NOT NULL DEFAULT 0,
    `settled_position`       decimal(34, 4) NOT NULL DEFAULT 0,
    `user_data_1`            text                    DEFAULT NULL,
    `user_data_2`            text                    DEFAULT NULL,
    `user_data_3`            text                    DEFAULT NULL,
    `created_at`             bigint         NOT NULL,
    `updated_at`             bigint         NOT NULL,
    `rec_created_at`         bigint                  DEFAULT NULL,
    `rec_updated_at`         bigint                  DEFAULT NULL,
    `rec_version`            int                     DEFAULT NULL,
    PRIMARY KEY (`wallet_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE `mwe_transfer_reservation`
(
    `reservation_id`         bigint         NOT NULL,
    `source_wallet_id`       bigint         NOT NULL,
    `destination_wallet_id`  bigint         NOT NULL,
    `amount`                 decimal(34, 4) NOT NULL,
    `created_at`             bigint NOT NULL,
    `committed_at`           bigint DEFAULT NULL,
    PRIMARY KEY (`reservation_id`),
    KEY `mwe_wallet_mwe_transfer_reservation_source_FK_IDX` (`source_wallet_id`),
    KEY `mwe_wallet_mwe_transfer_reservation_destination_FK_IDX` (`destination_wallet_id`),
    CONSTRAINT `mwe_wallet_mwe_transfer_reservation_source_FK` FOREIGN KEY (`source_wallet_id`) REFERENCES `mwe_wallet` (`wallet_id`),
    CONSTRAINT `mwe_wallet_mwe_transfer_reservation_destination_FK` FOREIGN KEY (`destination_wallet_id`) REFERENCES `mwe_wallet` (`wallet_id`),
    CHECK (`amount` > 0 AND `source_wallet_id` <> `destination_wallet_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE `mwe_history_gate`
(
    `gate_id` tinyint NOT NULL,
    PRIMARY KEY (`gate_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

INSERT INTO `mwe_history_gate` (`gate_id`) VALUES (1);

CREATE TABLE `mwe_wallet_event`
(
    `event_id`             bigint NOT NULL AUTO_INCREMENT,
    `settlement_window_id` bigint DEFAULT NULL,
    `action_at_micros`     bigint NOT NULL,
    PRIMARY KEY (`event_id`),
    UNIQUE KEY `mwe_wallet_event_01_UK` (`settlement_window_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE `mwe_wallet_history`
(
    `wallet_id`        bigint         NOT NULL,
    `event_id`         bigint         NOT NULL,
    `cash`             decimal(34, 4) NOT NULL,
    `liquidity`        decimal(34, 4) NOT NULL,
    `reserved`         decimal(34, 4) NOT NULL,
    `position`         decimal(34, 4) NOT NULL,
    `settled_position` decimal(34, 4) NOT NULL,
    PRIMARY KEY (`wallet_id`, `event_id`),
    KEY `mwe_wallet_event_mwe_wallet_history_FK_IDX` (`event_id`),
    CONSTRAINT `mwe_wallet_mwe_wallet_history_FK` FOREIGN KEY (`wallet_id`) REFERENCES `mwe_wallet` (`wallet_id`),
    CONSTRAINT `mwe_wallet_event_mwe_wallet_history_FK` FOREIGN KEY (`event_id`) REFERENCES `mwe_wallet_event` (`event_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE `mwe_hub_settlement`
(
    `hub_settlement_id` tinyint        NOT NULL,
    `debits_posted`     decimal(65, 4) NOT NULL DEFAULT 0,
    `credits_posted`    decimal(65, 4) NOT NULL DEFAULT 0,
    PRIMARY KEY (`hub_settlement_id`),
    CHECK (`hub_settlement_id` = 1)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

INSERT INTO `mwe_hub_settlement` (`hub_settlement_id`) VALUES (1);

CREATE TABLE `mwe_settlement_posting`
(
    `settlement_posting_id`     decimal(65, 0) NOT NULL,
    `previous_window_id`        bigint         NOT NULL,
    `current_window_id`         bigint         NOT NULL,
    `wallet_id`                 bigint         NOT NULL,
    `direction`                 varchar(16)    NOT NULL,
    `amount`                    decimal(34, 4) NOT NULL,
    `previous_settled_position` decimal(34, 4) NOT NULL,
    `current_settled_position`  decimal(34, 4) NOT NULL,
    `event_id`                  bigint         NOT NULL,
    `action_at_micros`          bigint         NOT NULL,
    PRIMARY KEY (`settlement_posting_id`),
    UNIQUE KEY `mwe_settlement_posting_01_UK` (`current_window_id`, `wallet_id`),
    UNIQUE KEY `mwe_settlement_posting_02_UK` (`event_id`),
    KEY `mwe_wallet_mwe_settlement_posting_FK_IDX` (`wallet_id`, `event_id`),
    CONSTRAINT `mwe_wallet_mwe_settlement_posting_FK` FOREIGN KEY (`wallet_id`) REFERENCES `mwe_wallet` (`wallet_id`),
    CONSTRAINT `mwe_wallet_event_mwe_settlement_posting_FK` FOREIGN KEY (`event_id`) REFERENCES `mwe_wallet_event` (`event_id`),
    CHECK (`amount` > 0 AND `previous_window_id` <> `current_window_id`),
    CHECK ((`direction` = 'PAYABLE' AND `current_settled_position` = `previous_settled_position` + `amount`)
        OR (`direction` = 'RECEIVABLE' AND `current_settled_position` = `previous_settled_position` - `amount`))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;
