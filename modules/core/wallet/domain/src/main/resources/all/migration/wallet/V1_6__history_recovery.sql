CREATE TABLE `wlt_history_recovery`
(
    `attempt_id` varchar(36) NOT NULL,
    `reservation_id` decimal(65, 0) DEFAULT NULL,
    `wallet_id` bigint DEFAULT NULL,
    `window_id` bigint DEFAULT NULL,
    `retry_at` bigint NOT NULL,
    `attempts` int NOT NULL DEFAULT 0,
    PRIMARY KEY (`attempt_id`),
    KEY `wlt_history_recovery_01_IDX` (`retry_at`, `attempt_id`),
    CHECK ((`reservation_id` IS NOT NULL AND `window_id` IS NULL AND `wallet_id` IS NULL)
        OR (`reservation_id` IS NULL AND `window_id` IS NOT NULL))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
