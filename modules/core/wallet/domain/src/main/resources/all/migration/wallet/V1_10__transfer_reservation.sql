CREATE TABLE `wlt_transfer_reservation`
(
    `reservation_id` decimal(65, 0) NOT NULL,
    `source_wallet_id` bigint NOT NULL,
    `destination_wallet_id` bigint NOT NULL,
    `amount` decimal(34, 4) NOT NULL,
    `currency` varchar(3) NOT NULL,
    `status` varchar(16) NOT NULL,
    `rec_created_at` bigint DEFAULT NULL,
    `rec_updated_at` bigint DEFAULT NULL,
    `rec_version` int DEFAULT NULL,
    PRIMARY KEY (`reservation_id`),
    KEY `wlt_wallet_wlt_transfer_reservation_source_FK_IDX` (`source_wallet_id`),
    KEY `wlt_wallet_wlt_transfer_reservation_destination_FK_IDX` (`destination_wallet_id`),
    CONSTRAINT `wlt_wallet_wlt_transfer_reservation_source_FK` FOREIGN KEY (`source_wallet_id`) REFERENCES `wlt_wallet` (`wallet_id`),
    CONSTRAINT `wlt_wallet_wlt_transfer_reservation_destination_FK` FOREIGN KEY (`destination_wallet_id`) REFERENCES `wlt_wallet` (`wallet_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
