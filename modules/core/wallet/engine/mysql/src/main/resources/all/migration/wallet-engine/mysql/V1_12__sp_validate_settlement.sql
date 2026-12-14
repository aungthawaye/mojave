DELIMITER $$

CREATE PROCEDURE `sp_validate_settlement`(
    IN `p_wallet_id` BIGINT,
    IN `p_previous` BIGINT,
    IN `p_current` BIGINT,
    IN `p_delta` DECIMAL(34, 4),
    OUT `p_existing` BOOLEAN,
    OUT `p_before` DECIMAL(34, 4)
)
BEGIN
    DECLARE `v_start` BIGINT;
    DECLARE `v_end` BIGINT;
    DECLARE `v_last` BIGINT;
    DECLARE `v_opening` DECIMAL(34, 4);
    DECLARE `v_closing` DECIMAL(34, 4);

    /* Lock first so concurrent submissions see the winning receipt before validating a new posting. */
    SELECT -`settled_position` INTO `p_before`
    FROM `mwe_wallet` WHERE `wallet_id` = `p_wallet_id` FOR UPDATE;

    IF `p_before` IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MYSQL_ERRNO = 30002, MESSAGE_TEXT = 'Settlement wallet does not exist.';
    END IF;

    SET `p_existing` = EXISTS (
        SELECT 1 FROM `mwe_settlement_posting`
        WHERE `wallet_id` = `p_wallet_id` AND `current_window_id` = `p_current`
    );

    IF `p_existing` THEN
        IF NOT EXISTS (
            SELECT 1 FROM `mwe_settlement_posting`
            WHERE `wallet_id` = `p_wallet_id` AND `current_window_id` = `p_current`
              AND `previous_window_id` = `p_previous`
              AND `current_settled_position` - `previous_settled_position` = `p_delta`
        ) THEN
            SIGNAL SQLSTATE '45000' SET MYSQL_ERRNO = 30010, MESSAGE_TEXT = 'Conflicting settlement request.';
        END IF;
    ELSE
        SET `v_start` = (SELECT `event_id` FROM `mwe_wallet_event` WHERE `settlement_window_id` = `p_previous`);
        SET `v_end` = (SELECT `event_id` FROM `mwe_wallet_event` WHERE `settlement_window_id` = `p_current`);

        IF `v_start` IS NULL OR `v_end` IS NULL OR `v_start` >= `v_end` THEN
            SIGNAL SQLSTATE '45000' SET MYSQL_ERRNO = 30010, MESSAGE_TEXT = 'Invalid settlement cutoffs.';
        END IF;

        SET `v_last` = (
            SELECT `e`.`event_id` FROM `mwe_settlement_posting` `p`
            JOIN `mwe_wallet_event` `e` ON `e`.`settlement_window_id` = `p`.`current_window_id`
            WHERE `p`.`wallet_id` = `p_wallet_id` ORDER BY `p`.`event_id` DESC LIMIT 1
        );

        SET `v_opening` = COALESCE((
            SELECT `position` FROM `mwe_wallet_history`
            WHERE `wallet_id` = `p_wallet_id` AND `event_id` <= `v_start`
            ORDER BY `event_id` DESC LIMIT 1
        ), 0);

        SET `v_closing` = (
            SELECT `position` FROM `mwe_wallet_history`
            WHERE `wallet_id` = `p_wallet_id` AND `event_id` <= `v_end`
            ORDER BY `event_id` DESC LIMIT 1
        );

        /* Stored Position is payable-positive. The receipt uses the opposite sign convention. */
        IF `v_last` > `v_start` OR `v_opening` <> `p_before` OR `v_closing` IS NULL
            OR `v_closing` - `v_opening` <> `p_delta` THEN
            SIGNAL SQLSTATE '45000' SET MYSQL_ERRNO = 30010, MESSAGE_TEXT = 'Settlement conflicts with wallet history.';
        END IF;
    END IF;
END $$

CREATE PROCEDURE `sp_record_settlement`(
    IN `p_posting_id` DECIMAL(65, 0),
    IN `p_wallet_id` BIGINT,
    IN `p_previous` BIGINT,
    IN `p_current` BIGINT,
    IN `p_before` DECIMAL(34, 4),
    IN `p_delta` DECIMAL(34, 4)
)
BEGIN
    DECLARE `v_event` BIGINT;

    UPDATE `mwe_wallet`
    SET `settled_position` = `settled_position` - `p_delta`, `updated_at` = UNIX_TIMESTAMP()
    WHERE `wallet_id` = `p_wallet_id`;

    CALL `sp_record_wallet_history`(`p_wallet_id`, NULL);
    SET `v_event` = LAST_INSERT_ID();

    INSERT INTO `mwe_settlement_posting` (
        `settlement_posting_id`, `previous_window_id`, `current_window_id`, `wallet_id`,
        `direction`, `amount`, `previous_settled_position`, `current_settled_position`,
        `event_id`, `action_at_micros`)
    SELECT `p_posting_id`, `p_previous`, `p_current`, `p_wallet_id`,
           IF(`p_delta` > 0, 'PAYABLE', 'RECEIVABLE'), ABS(`p_delta`), `p_before`, `p_before` + `p_delta`,
           `event_id`, `action_at_micros`
    FROM `mwe_wallet_event` WHERE `event_id` = `v_event`;

    IF ROW_COUNT() <> 1 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Settlement history event is missing.';
    END IF;
END $$

DELIMITER ;
