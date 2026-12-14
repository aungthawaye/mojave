DELIMITER $$

CREATE PROCEDURE `sp_create_settlement_cutoff`(IN `p_window_id` BIGINT)
BEGIN
    DECLARE `v_gate` TINYINT;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;

    /* No earlier event may still be uncommitted when the marker is assigned. */
    SELECT `gate_id` INTO `v_gate` FROM `mwe_history_gate` WHERE `gate_id` = 1 FOR UPDATE;

    IF `v_gate` IS NULL OR `p_window_id` IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Missing wallet gate or settlement window.';
    END IF;

    IF NOT EXISTS (SELECT 1 FROM `mwe_wallet_event` WHERE `settlement_window_id` = `p_window_id`) THEN
        INSERT INTO `mwe_wallet_event` (`settlement_window_id`, `action_at_micros`)
        VALUES (`p_window_id`, UNIX_TIMESTAMP(SYSDATE(6)) * 1000000);
    END IF;

    COMMIT;
END $$

DELIMITER ;
