ALTER TABLE `wlt_transfer_reservation`
    ADD COLUMN `retry_at` bigint DEFAULT NULL AFTER `status`,
    ADD COLUMN `attempts` int NOT NULL DEFAULT 0 AFTER `retry_at`,
    ADD KEY `wlt_transfer_reservation_01_IDX` (`status`, `retry_at`, `reservation_id`);
