DELIMITER $$

CREATE PROCEDURE `sp_record_wallet_history`(
    IN `p_wallet_id` BIGINT,
    IN `p_counterparty_id` BIGINT
)
BEGIN
    DECLARE `v_gate` TINYINT;
    DECLARE `v_event_id` BIGINT;

    /* Call after locking and updating the affected wallets. Hold the shared lock until commit. */
    SELECT `gate_id` INTO `v_gate` FROM `mwe_history_gate` WHERE `gate_id` = 1 FOR SHARE;

    IF `v_gate` IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Wallet history gate is missing.';
    END IF;

    INSERT INTO `mwe_wallet_event` (`action_at_micros`)
    VALUES (UNIX_TIMESTAMP(SYSDATE(6)) * 1000000);

    SET `v_event_id` = LAST_INSERT_ID();

    INSERT INTO `mwe_wallet_history` (`wallet_id`, `event_id`, `cash`, `liquidity`, `reserved`, `position`, `settled_position`)
    SELECT `wallet_id`, `v_event_id`, `cash`, `liquidity`, `reserved`, `position`, `settled_position`
    FROM `mwe_wallet`
    WHERE `wallet_id` IN (`p_wallet_id`, `p_counterparty_id`);

    IF ROW_COUNT() <> IF(`p_counterparty_id` IS NULL, 1, 2) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Incomplete wallet history event.';
    END IF;
END $$

DELIMITER ;
