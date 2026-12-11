CREATE TABLE `mwe_wallet`
(
    `walletId`       bigint         NOT NULL,
    `cash`           decimal(34, 4) NOT NULL DEFAULT 0,
    `capacity`       decimal(34, 4) NOT NULL DEFAULT 0,
    `reserved`       decimal(34, 4) NOT NULL DEFAULT 0,
    `position`       decimal(34, 4) NOT NULL DEFAULT 0,
    `userData1`      text                    DEFAULT NULL,
    `userData2`      text                    DEFAULT NULL,
    `userData3`      text                    DEFAULT NULL,
    `createdAt`      bigint         NOT NULL,
    `updatedAt`      bigint         NOT NULL,
    `rec_created_at` bigint                  DEFAULT NULL,
    `rec_updated_at` bigint                  DEFAULT NULL,
    `rec_version`    int                     DEFAULT NULL,
    PRIMARY KEY (`walletId`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;
