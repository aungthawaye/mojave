ALTER TABLE `wlt_wallet`
    ADD COLUMN `lifecycle` varchar(16) NOT NULL DEFAULT 'ACTIVE' AFTER `created_at`;

CREATE TABLE `wlt_command` (
    `command_id` bigint NOT NULL,
    `command_type` varchar(128) NOT NULL,
    `fingerprint` varchar(32) NOT NULL,
    `request_json` longtext NOT NULL,
    `response_json` longtext DEFAULT NULL,
    `rec_created_at` bigint NOT NULL,
    `rec_updated_at` bigint NOT NULL,
    `rec_version` bigint NOT NULL DEFAULT 0,
    PRIMARY KEY (`command_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
