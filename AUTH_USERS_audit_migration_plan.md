# AUTH_USERS audit migration plan (not executed)

The entity currently maps `USR_ACPT_TS_UTC_OSFT`; the customer tables use
`*_ACPT_TS_UTC_OFST`. The application must not start with the entity renamed
until the existing database column has been preserved under the corrected
name.

1. Stop the customer service and take a verified backup of the target schema.
2. Inspect `INFORMATION_SCHEMA.COLUMNS` for both names on `AUTH_USERS`.
3. If only `USR_ACPT_TS_UTC_OSFT` exists, rename it in place with MySQL:

   ```sql
   ALTER TABLE AUTH_USERS
     CHANGE COLUMN USR_ACPT_TS_UTC_OSFT USR_ACPT_TS_UTC_OFST VARCHAR(6) NULL;
   ```

   `CHANGE COLUMN` preserves all values in the renamed column.
4. If both columns exist, compare row counts and values first. Abort if any row
   has two different non-null offsets. Otherwise copy old values into null new
   values, verify the old non-null count is fully represented in the new column,
   Keep the old column. Ask before dropping it in a later cleanup; this task
   does not remove an existing column.
5. Update the entity mapping to `USR_ACPT_TS_UTC_OFST`, start the service, and
   verify the schema and a create/update audit row before reopening traffic.

No database command has been run. Approval is needed before executing these
steps against any database. Existing audit values should be corrected only in
a separate, explicitly approved data repair after the target and repair rules
are reviewed.
