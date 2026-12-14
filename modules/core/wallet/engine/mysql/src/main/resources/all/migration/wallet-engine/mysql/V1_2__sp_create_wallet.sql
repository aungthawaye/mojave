DELIMITER $$

CREATE PROCEDURE `sp_create_wallet`(
                                   IN `p_wallet_id`  BIGINT,
                                   IN `p_user_data_1` TEXT,
                                   IN `p_user_data_2` TEXT,
                                   IN `p_user_data_3` TEXT)
BEGIN
    DECLARE `v_created_at` BIGINT;
    DECLARE `v_error_message` VARCHAR(128);

    DECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;

    IF EXISTS (SELECT 1 FROM `mwe_wallet` WHERE `wallet_id` = `p_wallet_id`) THEN
        SET `v_error_message` = CONCAT(
            'Wallet Id ', `p_wallet_id`, ' is already taken in Engine.'
        );

        SIGNAL SQLSTATE '45000'
            SET MYSQL_ERRNO = 30001,
                MESSAGE_TEXT = `v_error_message`;
    END IF;

    SET `v_created_at` = UNIX_TIMESTAMP();

    INSERT INTO `mwe_wallet` (`wallet_id`,
                              `cash`,
                              `liquidity`,
                              `reserved`,
                              `position`,
                              `user_data_1`,
                              `user_data_2`,
                              `user_data_3`,
                              `created_at`,
                              `updated_at`)
    VALUES (`p_wallet_id`,
            0,
            0,
            0,
            0,
            `p_user_data_1`,
            `p_user_data_2`,
            `p_user_data_3`,
            `v_created_at`,
            `v_created_at`);

    CALL `sp_record_wallet_history`(`p_wallet_id`, NULL);

    COMMIT;
END $$

DELIMITER ;
