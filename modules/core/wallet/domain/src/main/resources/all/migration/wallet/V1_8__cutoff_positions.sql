CREATE TABLE `wlt_cutoff_window`
(
    `cutoff_id` bigint NOT NULL,
    `previous_cutoff_id` bigint DEFAULT NULL,
    `engine_timestamp` bigint NOT NULL,
    `total_payable` decimal(34, 4) NOT NULL,
    `total_receivable` decimal(34, 4) NOT NULL,
    `wallet_count` int NOT NULL,
    `cutoff_at` bigint NOT NULL,
    `rec_created_at` bigint DEFAULT NULL,
    `rec_updated_at` bigint DEFAULT NULL,
    `rec_version` int DEFAULT NULL,
    PRIMARY KEY (`cutoff_id`),
    UNIQUE KEY `wlt_cutoff_window_01_UK` (`previous_cutoff_id`),
    CONSTRAINT `wlt_cutoff_window_wlt_cutoff_window_FK` FOREIGN KEY (`previous_cutoff_id`)
        REFERENCES `wlt_cutoff_window` (`cutoff_id`),
    CHECK (`total_payable` = `total_receivable`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE `wlt_cutoff_position`
(
    `cutoff_position_id` bigint NOT NULL AUTO_INCREMENT,
    `cutoff_id` bigint NOT NULL,
    `wallet_id` bigint NOT NULL,
    `opening_position` decimal(34, 4) NOT NULL,
    `closing_position` decimal(34, 4) NOT NULL,
    `payable` decimal(34, 4) NOT NULL,
    `receivable` decimal(34, 4) NOT NULL,
    `rec_created_at` bigint DEFAULT NULL,
    `rec_updated_at` bigint DEFAULT NULL,
    `rec_version` int DEFAULT NULL,
    PRIMARY KEY (`cutoff_position_id`),
    UNIQUE KEY `wlt_cutoff_position_01_UK` (`cutoff_id`, `wallet_id`),
    KEY `wlt_wallet_wlt_cutoff_position_FK_IDX` (`wallet_id`),
    CONSTRAINT `wlt_cutoff_window_wlt_cutoff_position_FK` FOREIGN KEY (`cutoff_id`)
        REFERENCES `wlt_cutoff_window` (`cutoff_id`),
    CONSTRAINT `wlt_wallet_wlt_cutoff_position_FK` FOREIGN KEY (`wallet_id`)
        REFERENCES `wlt_wallet` (`wallet_id`),
    CHECK (`payable` >= 0 AND `receivable` >= 0 AND (`payable` = 0 OR `receivable` = 0)),
    CHECK (`closing_position` - `opening_position` = `receivable` - `payable`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

/* One durable cursor for this Wallet engine. Only cutoff requests lock this row. */
CREATE TABLE `wlt_cutoff_cursor`
(
    `id` tinyint NOT NULL,
    `active_id` bigint DEFAULT NULL,
    `completed_id` bigint DEFAULT NULL,
    PRIMARY KEY (`id`),
    CHECK (`id` = 1)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

INSERT INTO `wlt_cutoff_cursor` (`id`) VALUES (1);
