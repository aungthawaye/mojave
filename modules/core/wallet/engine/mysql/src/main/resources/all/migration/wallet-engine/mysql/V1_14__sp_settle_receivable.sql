DELIMITER $$

CREATE PROCEDURE `sp_settle_receivable`(
    IN `p_posting_id` DECIMAL(65, 0),
    IN `p_wallet_id` BIGINT,
    IN `p_previous` BIGINT,
    IN `p_current` BIGINT,
    IN `p_amount` DECIMAL(34, 4)
)
BEGIN
    DECLARE `v_existing` BOOLEAN;
    DECLARE `v_before` DECIMAL(34, 4);

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;

    IF `p_amount` IS NULL OR `p_amount` <= 0 THEN
        SIGNAL SQLSTATE '45000' SET MYSQL_ERRNO = 30010, MESSAGE_TEXT = 'Invalid settlement amount.';
    END IF;

    CALL `sp_validate_settlement`(
        `p_wallet_id`, `p_previous`, `p_current`, -`p_amount`, `v_existing`, `v_before`);

    IF NOT `v_existing` THEN
        CALL `sp_record_settlement`(
            `p_posting_id`, `p_wallet_id`, `p_previous`, `p_current`, `v_before`, -`p_amount`);

        UPDATE `mwe_hub_settlement`
        SET `debits_posted` = `debits_posted` + `p_amount`
        WHERE `hub_settlement_id` = 1;

        IF ROW_COUNT() <> 1 THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Hub Settlement account is missing.';
        END IF;
    END IF;

    COMMIT;
END $$

DELIMITER ;
