DELIMITER $$

CREATE PROCEDURE `sp_lock_transfer_wallets`(IN p_source BIGINT, IN p_destination BIGINT)
BEGIN
    DECLARE v_id BIGINT;
    DECLARE EXIT HANDLER FOR NOT FOUND
        SIGNAL SQLSTATE '45000' SET MYSQL_ERRNO = 30002, MESSAGE_TEXT = 'Transfer wallet does not exist.';

    SELECT `wallet_id` INTO v_id FROM `mwe_wallet`
    WHERE `wallet_id` = LEAST(p_source, p_destination) FOR UPDATE;

    SELECT `wallet_id` INTO v_id FROM `mwe_wallet`
    WHERE `wallet_id` = GREATEST(p_source, p_destination) FOR UPDATE;
END $$

DELIMITER ;
