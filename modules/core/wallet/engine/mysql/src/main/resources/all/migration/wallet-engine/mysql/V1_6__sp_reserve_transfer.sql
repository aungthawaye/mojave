DELIMITER $$

CREATE PROCEDURE `sp_reserve_transfer`(
    IN p_reservation_id BIGINT,
    IN p_source BIGINT,
    IN p_destination BIGINT,
    IN p_amount DECIMAL(34, 4)
)
BEGIN
    DECLARE v_now BIGINT;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;

    CALL `sp_lock_transfer_wallets`(p_source, p_destination);

    SET v_now = UNIX_TIMESTAMP();

    UPDATE `mwe_wallet`
    SET `reserved` = `reserved` + p_amount, `updated_at` = v_now
    WHERE `wallet_id` = p_source
      AND p_amount <= `liquidity` - `reserved`;

    IF ROW_COUNT() <> 1 THEN
        SIGNAL SQLSTATE '45000'
            SET MYSQL_ERRNO = 30008, MESSAGE_TEXT = 'Insufficient liquidity for transfer.';
    END IF;

    INSERT INTO `mwe_transfer_reservation` (
        `reservation_id`, `source_wallet_id`, `destination_wallet_id`, `amount`, `created_at`
    ) VALUES (
        p_reservation_id, p_source, p_destination, p_amount, v_now
    );

    CALL `sp_record_wallet_history`(`p_source`, NULL);

    COMMIT;
END $$

DELIMITER ;
