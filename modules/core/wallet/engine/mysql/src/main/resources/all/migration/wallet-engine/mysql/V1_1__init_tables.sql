CREATE TABLE `mwe_wallet`
(
    `wallet_id`              bigint         NOT NULL,
    `cash`                   decimal(34, 4) NOT NULL DEFAULT 0,
    `liquidity`              decimal(34, 4) NOT NULL DEFAULT 0,
    `reserved`               decimal(34, 4) NOT NULL DEFAULT 0,
    `position`               decimal(34, 4) NOT NULL DEFAULT 0,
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

CREATE TABLE `mwe_wallet_event`
(
    `event_id`             bigint NOT NULL AUTO_INCREMENT,
    `action_at_micros`     bigint NOT NULL,
    PRIMARY KEY (`event_id`)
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
    PRIMARY KEY (`wallet_id`, `event_id`),
    KEY `mwe_wallet_event_mwe_wallet_history_FK_IDX` (`event_id`),
    CONSTRAINT `mwe_wallet_mwe_wallet_history_FK` FOREIGN KEY (`wallet_id`) REFERENCES `mwe_wallet` (`wallet_id`),
    CONSTRAINT `mwe_wallet_event_mwe_wallet_history_FK` FOREIGN KEY (`event_id`) REFERENCES `mwe_wallet_event` (`event_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE `mwe_position_cutoff`
(
    `cutoff_id` bigint NOT NULL,
    `previous_cutoff_id` bigint DEFAULT NULL,
    `engine_timestamp` bigint NOT NULL,
    `total_payable` decimal(34, 4) NOT NULL DEFAULT 0,
    `total_receivable` decimal(34, 4) NOT NULL DEFAULT 0,
    `wallet_count` int NOT NULL DEFAULT 0,
    `created_at` bigint NOT NULL,
    PRIMARY KEY (`cutoff_id`),
    UNIQUE KEY `mwe_position_cutoff_01_UK` (`previous_cutoff_id`),
    CONSTRAINT `mwe_position_cutoff_mwe_position_cutoff_FK` FOREIGN KEY (`previous_cutoff_id`)
        REFERENCES `mwe_position_cutoff` (`cutoff_id`),
    CHECK (`total_payable` = `total_receivable`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE `mwe_position_cutoff_detail`
(
    `cutoff_id` bigint NOT NULL,
    `wallet_id` bigint NOT NULL,
    `opening_position` decimal(34, 4) NOT NULL,
    `closing_position` decimal(34, 4) NOT NULL,
    `payable` decimal(34, 4) GENERATED ALWAYS AS (GREATEST(`opening_position` - `closing_position`, 0)) STORED,
    `receivable` decimal(34, 4) GENERATED ALWAYS AS (GREATEST(`closing_position` - `opening_position`, 0)) STORED,
    PRIMARY KEY (`cutoff_id`, `wallet_id`),
    CONSTRAINT `mwe_position_cutoff_mwe_position_cutoff_detail_FK`
        FOREIGN KEY (`cutoff_id`) REFERENCES `mwe_position_cutoff` (`cutoff_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE `mwe_position_cutoff_cursor`
(
    `id` tinyint NOT NULL,
    `last_cutoff_id` bigint DEFAULT NULL,
    PRIMARY KEY (`id`),
    KEY `mwe_position_cutoff_mwe_position_cutoff_cursor_FK_IDX` (`last_cutoff_id`),
    CONSTRAINT `mwe_position_cutoff_mwe_position_cutoff_cursor_FK` FOREIGN KEY (`last_cutoff_id`)
        REFERENCES `mwe_position_cutoff` (`cutoff_id`),
    CHECK (`id` = 1)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

INSERT INTO `mwe_position_cutoff_cursor` (`id`) VALUES (1);
