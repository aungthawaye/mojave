CREATE TABLE `wlt_position_history`
(
    `reservation_id` decimal(65, 0) NOT NULL,
    `source_wallet_id` bigint NOT NULL,
    `destination_wallet_id` bigint NOT NULL,
    `amount` decimal(34, 4) NOT NULL,
    `action_second` bigint NOT NULL,
    `action_nano` int NOT NULL,
    `rec_created_at` bigint DEFAULT NULL,
    `rec_updated_at` bigint DEFAULT NULL,
    `rec_version` int DEFAULT NULL,
    PRIMARY KEY (`reservation_id`),
    KEY `wlt_wallet_wlt_position_history_source_FK_IDX` (`source_wallet_id`),
    KEY `wlt_wallet_wlt_position_history_destination_FK_IDX` (`destination_wallet_id`),
    CONSTRAINT `wlt_wallet_wlt_position_history_source_FK` FOREIGN KEY (`source_wallet_id`) REFERENCES `wlt_wallet` (`wallet_id`),
    CONSTRAINT `wlt_wallet_wlt_position_history_destination_FK` FOREIGN KEY (`destination_wallet_id`) REFERENCES `wlt_wallet` (`wallet_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE `wlt_settlement_cutoff`
(
    `window_id` bigint NOT NULL,
    `wallet_operation_id` decimal(65, 0) NOT NULL,
    `engine_timestamp` bigint NOT NULL,
    `action_second` bigint NOT NULL,
    `action_nano` int NOT NULL,
    `rec_created_at` bigint DEFAULT NULL,
    `rec_updated_at` bigint DEFAULT NULL,
    `rec_version` int DEFAULT NULL,
    PRIMARY KEY (`window_id`),
    UNIQUE KEY `wlt_settlement_cutoff_01_UK` (`wallet_operation_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE `wlt_settlement`
(
    `wallet_operation_id` decimal(65, 0) NOT NULL,
    `wallet_id` bigint NOT NULL,
    `previous_window_id` bigint NOT NULL,
    `current_window_id` bigint NOT NULL,
    `direction` varchar(16) NOT NULL,
    `amount` decimal(34, 4) NOT NULL,
    `previous_settled_position` decimal(34, 4) NOT NULL,
    `current_settled_position` decimal(34, 4) NOT NULL,
    `engine_timestamp` bigint NOT NULL,
    `action_second` bigint NOT NULL,
    `action_nano` int NOT NULL,
    `rec_created_at` bigint DEFAULT NULL,
    `rec_updated_at` bigint DEFAULT NULL,
    `rec_version` int DEFAULT NULL,
    PRIMARY KEY (`wallet_operation_id`),
    KEY `wlt_wallet_wlt_settlement_FK_IDX` (`wallet_id`),
    KEY `wlt_settlement_cutoff_wlt_settlement_previous_FK_IDX` (`previous_window_id`),
    KEY `wlt_settlement_cutoff_wlt_settlement_current_FK_IDX` (`current_window_id`),
    UNIQUE KEY `wlt_settlement_01_UK` (`wallet_id`, `current_window_id`),
    CONSTRAINT `wlt_settlement_cutoff_wlt_settlement_previous_FK` FOREIGN KEY (`previous_window_id`) REFERENCES `wlt_settlement_cutoff` (`window_id`),
    CONSTRAINT `wlt_settlement_cutoff_wlt_settlement_current_FK` FOREIGN KEY (`current_window_id`) REFERENCES `wlt_settlement_cutoff` (`window_id`),
    CONSTRAINT `wlt_wallet_wlt_settlement_FK` FOREIGN KEY (`wallet_id`) REFERENCES `wlt_wallet` (`wallet_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
