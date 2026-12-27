-- FD_ACCOUNTS.FDA_CATEGORY_CD now holds every applied category, comma-separated (e.g. WOMEN,SENIOR_CITIZEN).
-- Hibernate ddl-auto=update does not widen an existing column, so run this once per database (fd_db, fd_db_test).
ALTER TABLE FD_ACCOUNTS MODIFY FDA_CATEGORY_CD VARCHAR(100);
