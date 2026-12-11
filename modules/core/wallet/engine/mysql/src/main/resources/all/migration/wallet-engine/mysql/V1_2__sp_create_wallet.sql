DELIMITER $$

CREATE PROCEDURE `sp_create_wallet`(
                                   IN `p_wallet_id`  BIGINT,
                                   IN `p_user_data1` TEXT,
                                   IN `p_user_data2` TEXT,
                                   IN `p_user_data3` TEXT)
BEGIN
    DECLARE `v_created_at` BIGINT;
    DECLARE `v_error_message` VARCHAR(128);

    DECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;

    IF EXISTS (SELECT 1 FROM `mwe_wallet` WHERE `walletId` = `p_wallet_id`) THEN
        SET `v_error_message` = CONCAT(
            'Wallet Id ', `p_wallet_id`, ' is already taken in Engine.'
        );

        SIGNAL SQLSTATE '45000'
            SET MYSQL_ERRNO = 30001,
                MESSAGE_TEXT = `v_error_message`;
    END IF;

    SET `v_created_at` = UNIX_TIMESTAMP();

    INSERT INTO `mwe_wallet` (`walletId`,
                              `cash`,
                              `capacity`,
                              `reserved`,
                              `position`,
                              `userData1`,
                              `userData2`,
                              `userData3`,
                              `createdAt`,
                              `updatedAt`)
    VALUES (`p_wallet_id`,
            0,
            0,
            0,
            0,
            `p_user_data1`,
            `p_user_data2`,
            `p_user_data3`,
            `v_created_at`,
            `v_created_at`);

    COMMIT;
END $$

DELIMITER ;
