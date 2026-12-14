DELIMITER $$

CREATE PROCEDURE `sp_allocate_liquidity`(
    IN p_wallet_id BIGINT,
    IN p_amount DECIMAL(34, 4)
)
BEGIN
    DECLARE v_available DECIMAL(34, 4);

    DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_available = NULL;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;

    SELECT `cash` INTO v_available
    FROM `mwe_wallet`
    WHERE `wallet_id` = p_wallet_id
    FOR UPDATE;

    IF v_available IS NULL THEN
        SIGNAL SQLSTATE '45000'
            SET MYSQL_ERRNO = 30002, MESSAGE_TEXT = 'Wallet does not exist in Engine.';
    END IF;

    IF v_available < p_amount THEN
        SIGNAL SQLSTATE '45000'
            SET MYSQL_ERRNO = 30007,
                MESSAGE_TEXT = 'Insufficient cash for allocation.';
    END IF;

    UPDATE `mwe_wallet`
    SET `cash` = `cash` - p_amount,
        `liquidity` = `liquidity` + p_amount,
        `updated_at` = UNIX_TIMESTAMP()
    WHERE `wallet_id` = p_wallet_id;

    CALL `sp_record_wallet_history`(`p_wallet_id`, NULL);

    COMMIT;
END $$

DELIMITER ;
