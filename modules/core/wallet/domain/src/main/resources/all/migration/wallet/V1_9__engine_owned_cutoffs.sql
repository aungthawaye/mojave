/* Engine receipts can arrive before the preceding window has been recorded. */
ALTER TABLE `wlt_cutoff_window` DROP FOREIGN KEY `wlt_cutoff_window_wlt_cutoff_window_FK`;

DROP TABLE `wlt_cutoff_cursor`;
