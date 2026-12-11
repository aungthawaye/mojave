CREATE TABLE `tf_wallet_command` (
    `transaction_id` bigint NOT NULL,
    `purpose` varchar(16) NOT NULL,
    `command_id` bigint NOT NULL,
    `rec_created_at` bigint NOT NULL,
    `rec_updated_at` bigint NOT NULL,
    `rec_version` bigint NOT NULL DEFAULT 0,
    PRIMARY KEY (`transaction_id`, `purpose`),
    UNIQUE KEY `tf_wallet_command_01_UK` (`command_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
