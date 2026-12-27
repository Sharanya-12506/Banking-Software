-- FD money columns now hold three decimals, matching the widest ISO 4217 minor unit the bank books in
-- (KWD, JOD, BHD, OMR fils are thousandths). At DECIMAL(18,2) MySQL silently rounded the third digit
-- away, so a 1.125 KWD posting landed as 1.13 and the ledger stopped tying out; the savings tables
-- (SB_*) were already DECIMAL(19,3).
-- Hibernate ddl-auto=update does not change the type of an existing column, so run this once per
-- database (fd_db, fd_db_test):
--   mysql -u root -p fd_db < widen_money_to_three_decimals.sql
-- Widening only adds room, so it cannot damage a stored value, and re-running it is a no-op. A table
-- that does not exist yet is skipped: Hibernate creates it from the entity, which already says three
-- decimals. Narrowing back to (18,2) would round away real data, so don't.

DROP PROCEDURE IF EXISTS fd_widen_money;
DELIMITER //
CREATE PROCEDURE fd_widen_money(IN tbl VARCHAR(64), IN col VARCHAR(64), IN nullability VARCHAR(8))
BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = tbl AND COLUMN_NAME = col) THEN
    SET @ddl = CONCAT('ALTER TABLE ', tbl, ' MODIFY ', col, ' DECIMAL(19,3) ', nullability);
    PREPARE stmt FROM @ddl;
    EXECUTE stmt;
    DEALLOCATE PREPARE stmt;
    SELECT CONCAT('widened  ', tbl, '.', col) AS result;
  ELSE
    SELECT CONCAT('skipped  ', tbl, '.', col, ' (not present yet)') AS result;
  END IF;
END //
DELIMITER ;

CALL fd_widen_money('FD_ACCOUNTS',    'FDA_PRINCIPAL_AMT',  'NOT NULL');
CALL fd_widen_money('FD_ACCOUNTS',    'FDA_PRINCIPAL_BAL',  'NULL');
CALL fd_widen_money('FD_ACCOUNTS',    'FDA_MAT_AMT',        'NULL');
CALL fd_widen_money('FD_TRANSACTIONS','FDT_AMT',            'NOT NULL');
CALL fd_widen_money('FD_TRANSACTIONS','FDT_BAL_BEFORE',     'NULL');
CALL fd_widen_money('FD_TRANSACTIONS','FDT_BAL_AFTER',      'NULL');
CALL fd_widen_money('FD_GL_ENTRIES',  'FDGE_AMT',           'NOT NULL');
CALL fd_widen_money('FD_GL_ACCOUNTS', 'FDGL_CURRENT_BAL',   'NULL');
CALL fd_widen_money('FD_STATEMENTS',  'STMT_PRINCIPAL_BAL', 'NOT NULL');
CALL fd_widen_money('FD_STATEMENTS',  'STMT_ACCRUED_INT',   'NOT NULL');

DROP PROCEDURE fd_widen_money;
