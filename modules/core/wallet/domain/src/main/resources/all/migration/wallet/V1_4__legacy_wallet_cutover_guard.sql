UPDATE `wlt_wallet` SET `lifecycle` = 'LEGACY'
WHERE `lifecycle` = 'ACTIVE'
  AND NOT EXISTS (SELECT 1 FROM `wlt_command` WHERE `command_id` = `wlt_wallet`.`wallet_id`);

ALTER TABLE `wlt_wallet` ALTER COLUMN `lifecycle` SET DEFAULT 'LEGACY';
