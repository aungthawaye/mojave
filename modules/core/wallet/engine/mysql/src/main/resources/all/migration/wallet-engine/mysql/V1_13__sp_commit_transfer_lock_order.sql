DELIMITER $$

DROP PROCEDURE IF EXISTS `sp_commit_transfer` $$

CREATE PROCEDURE `sp_commit_transfer`(IN p_reservation_id BIGINT)
BEGIN
    DECLARE v_source BIGINT;
    DECLARE v_destination BIGINT;
    DECLARE v_amount DECIMAL(34, 4);
    DECLARE v_now BIGINT;

    DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_source = NULL;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;

    /* Discover the participants without locking the reservation ahead of its wallets. */
    SELECT `source_wallet_id`, `destination_wallet_id`, `amount`
    INTO v_source, v_destination, v_amount
    FROM `mwe_transfer_reservation`
    WHERE `reservation_id` = p_reservation_id AND `committed_at` IS NULL;

    IF v_source IS NULL THEN
        SIGNAL SQLSTATE '45000'
            SET MYSQL_ERRNO = 30009, MESSAGE_TEXT = 'Reservation does not exist or is already committed.';
    END IF;

    CALL `sp_lock_transfer_wallets`(v_source, v_destination);

    SET v_now = UNIX_TIMESTAMP();

    /* Recheck the current row after both wallet locks, including a competing commit. */
    UPDATE `mwe_transfer_reservation`
    SET `committed_at` = v_now
    WHERE `reservation_id` = p_reservation_id
      AND `source_wallet_id` = v_source
      AND `destination_wallet_id` = v_destination
      AND `amount` = v_amount
      AND `committed_at` IS NULL;

    IF ROW_COUNT() <> 1 THEN
        SIGNAL SQLSTATE '45000'
            SET MYSQL_ERRNO = 30009, MESSAGE_TEXT = 'Reservation changed or was already committed.';
    END IF;

    UPDATE `mwe_wallet`
    SET `reserved` = `reserved` - v_amount,
        `liquidity` = `liquidity` - v_amount,
        `position` = `position` + v_amount,
        `updated_at` = v_now
    WHERE `wallet_id` = v_source
      AND `reserved` >= v_amount
      AND `reserved` <= `liquidity`;

    IF ROW_COUNT() <> 1 THEN
        SIGNAL SQLSTATE '45000'
            SET MYSQL_ERRNO = 30009, MESSAGE_TEXT = 'Reservation is inconsistent with wallet liquidity.';
    END IF;

    UPDATE `mwe_wallet`
    SET `liquidity` = `liquidity` + v_amount,
        `position` = `position` - v_amount,
        `updated_at` = v_now
    WHERE `wallet_id` = v_destination;

    CALL `sp_record_wallet_history`(`v_source`, `v_destination`);

    COMMIT;

    SELECT v_source AS `source_wallet_id`, v_destination AS `destination_wallet_id`,
           v_amount AS `amount`, v_now AS `committed_at`;
END $$

DELIMITER ;
