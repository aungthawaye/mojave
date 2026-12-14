DELIMITER $$

CREATE PROCEDURE `sp_deposit_cash`(
    IN `p_wallet_operation_id` DECIMAL(65, 0),
    IN `p_wallet_id` BIGINT,
    IN `p_amount` DECIMAL(34, 4)
)
BEGIN
    DECLARE `v_previous_balance` DECIMAL(34, 4);
    DECLARE `v_current_balance` DECIMAL(34, 4);
    DECLARE `v_action_at` BIGINT;
    DECLARE `v_wallet_found` BOOLEAN DEFAULT TRUE;
    DECLARE `v_error_message` VARCHAR(128);

    DECLARE CONTINUE HANDLER FOR NOT FOUND SET `v_wallet_found` = FALSE;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;

    SELECT `cash`
    INTO `v_previous_balance`
    FROM `mwe_wallet`
    WHERE `wallet_id` = `p_wallet_id`
    FOR UPDATE;

    IF NOT `v_wallet_found` THEN
        SET `v_error_message` = CONCAT(
            'Wallet Id ', COALESCE(CAST(`p_wallet_id` AS CHAR), 'null'),
            ' does not exist in Engine.'
        );

        SIGNAL SQLSTATE '45000'
            SET MYSQL_ERRNO = 30002,
                MESSAGE_TEXT = `v_error_message`;
    END IF;

    IF `v_previous_balance` > 999999999999999999999999999999.9999 - `p_amount` THEN
        SIGNAL SQLSTATE '45000'
            SET MYSQL_ERRNO = 30006,
                MESSAGE_TEXT = 'Deposit would exceed the maximum wallet cash balance.';
    END IF;

    SET `v_current_balance` = `v_previous_balance` + `p_amount`;
    SET `v_action_at` = UNIX_TIMESTAMP();

    UPDATE `mwe_wallet`
    SET `cash` = `v_current_balance`,
        `updated_at` = `v_action_at`
    WHERE `wallet_id` = `p_wallet_id`;

    CALL `sp_record_wallet_history`(`p_wallet_id`, NULL);

    COMMIT;

    SELECT `p_wallet_operation_id` AS `wallet_operation_id`,
           `v_previous_balance` AS `previous_balance`,
           `v_current_balance` AS `current_balance`,
           `v_action_at` AS `action_at`;
END $$

DELIMITER ;
