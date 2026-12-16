/* Retain historical data for audit without exposing it to the transfer recovery worker. */
RENAME TABLE `wlt_settlement_cutoff` TO `wlt_legacy_settlement_cutoff`,
             `wlt_settlement` TO `wlt_legacy_settlement`,
             `wlt_history_recovery` TO `wlt_legacy_history_recovery`;

CREATE TABLE `wlt_history_recovery`
(
    `attempt_id` varchar(36) NOT NULL,
    `reservation_id` decimal(65, 0) NOT NULL,
    `retry_at` bigint NOT NULL,
    `attempts` int NOT NULL DEFAULT 0,
    PRIMARY KEY (`attempt_id`),
    KEY `wlt_history_recovery_01_IDX` (`retry_at`, `attempt_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

INSERT INTO `wlt_history_recovery` (`attempt_id`, `reservation_id`, `retry_at`, `attempts`)
SELECT `attempt_id`, `reservation_id`, `retry_at`, `attempts`
FROM `wlt_legacy_history_recovery`
WHERE `reservation_id` IS NOT NULL;
