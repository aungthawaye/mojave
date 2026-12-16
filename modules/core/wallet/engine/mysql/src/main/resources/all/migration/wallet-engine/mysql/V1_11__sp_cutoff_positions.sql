DELIMITER $$

CREATE PROCEDURE `sp_cutoff_positions`(IN `p_cutoff_id` BIGINT)
BEGIN
    DECLARE `v_previous` BIGINT;
    DECLARE `v_payable` DECIMAL(34, 4);
    DECLARE `v_receivable` DECIMAL(34, 4);
    DECLARE `v_count` INT;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    SET TRANSACTION ISOLATION LEVEL READ COMMITTED;
    START TRANSACTION;

    /* Serialize cutoffs without locking wallet rows during the snapshot. */
    SELECT `last_cutoff_id` INTO `v_previous`
    FROM `mwe_position_cutoff_cursor` WHERE `id` = 1 FOR UPDATE;

    IF NOT EXISTS (SELECT 1 FROM `mwe_position_cutoff` WHERE `cutoff_id` = `p_cutoff_id`) THEN

        INSERT INTO `mwe_position_cutoff` (`cutoff_id`, `previous_cutoff_id`, `engine_timestamp`, `created_at`)
        VALUES (`p_cutoff_id`, `v_previous`, UNIX_TIMESTAMP(SYSDATE(6)) * 1000000, UNIX_TIMESTAMP());

        /* One statement sees both sides of each commit. MySQL stores outgoing as positive. */
        INSERT INTO `mwe_position_cutoff_detail` (`cutoff_id`, `wallet_id`, `opening_position`, `closing_position`)
        SELECT `p_cutoff_id`, `w`.`wallet_id`, COALESCE(`prior`.`closing_position`, 0), -`w`.`position`
        FROM `mwe_wallet` `w`
        LEFT JOIN `mwe_position_cutoff_detail` `prior`
            ON `prior`.`cutoff_id` = `v_previous` AND `prior`.`wallet_id` = `w`.`wallet_id`;

        SELECT COUNT(*), COALESCE(SUM(`payable`), 0), COALESCE(SUM(`receivable`), 0)
        INTO `v_count`, `v_payable`, `v_receivable`
        FROM `mwe_position_cutoff_detail` WHERE `cutoff_id` = `p_cutoff_id`;

        IF `v_payable` <> `v_receivable` THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Unbalanced wallet cutoff.';
        END IF;

        IF EXISTS (
            SELECT 1 FROM `mwe_position_cutoff_detail` `prior`
            LEFT JOIN `mwe_position_cutoff_detail` `current_detail`
                ON `current_detail`.`cutoff_id` = `p_cutoff_id` AND `current_detail`.`wallet_id` = `prior`.`wallet_id`
            WHERE `prior`.`cutoff_id` = `v_previous` AND `current_detail`.`wallet_id` IS NULL
        ) THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Missing wallet from previous cutoff.';
        END IF;

        UPDATE `mwe_position_cutoff`
        SET `total_payable` = `v_payable`, `total_receivable` = `v_receivable`, `wallet_count` = `v_count`
        WHERE `cutoff_id` = `p_cutoff_id`;

        UPDATE `mwe_position_cutoff_cursor` SET `last_cutoff_id` = `p_cutoff_id` WHERE `id` = 1;
    END IF;

    COMMIT;

    SELECT `h`.`previous_cutoff_id`, `h`.`engine_timestamp`, `h`.`total_payable`, `h`.`total_receivable`, `h`.`wallet_count`,
           `d`.`wallet_id`, `d`.`opening_position`, `d`.`closing_position`, `d`.`payable`, `d`.`receivable`
    FROM `mwe_position_cutoff` `h`
    LEFT JOIN `mwe_position_cutoff_detail` `d` ON `d`.`cutoff_id` = `h`.`cutoff_id`
    WHERE `h`.`cutoff_id` = `p_cutoff_id`
    ORDER BY `d`.`wallet_id`;
END $$

DELIMITER ;
