# Database

PostgreSQL is used for persistence, with the database schema versioned through Flyway. Versioned migrations and SQL callbacks are maintained outside application resources in `database/migration` and `database/callback`. In local and production environments, migrations are executed independently through the Flyway Maven Plugin before the API starts. The Spring Boot API does not execute Flyway at startup. Hibernate validates the existing schema against the entities through `spring.jpa.hibernate.ddl-auto=validate`, but does not modify it.

The `test` profile is intentionally different: Spring Boot-managed Flyway remains enabled for automated tests, using the filesystem migration directory and test database credentials.

---

## Migration History

- `V1__create_schema.sql` creates the initial schema: tables, constraints, indexes, and the `account_number_seq` sequence.
- `V2__increase_account_number_length.sql` widens `accounts.account_number` to 20 characters.
- `V3__add_transfer_code_to_transactions.sql` adds the nullable `transfer_code` column to `transactions`.
- `V4__add_transaction_history_index.sql` creates the index `idx_transactions_account_created_id` on `transactions (account_id, created_at DESC, id DESC)`, which supports the transaction history query.
- `V5__normalize_email_uniqueness.sql` lowercases the existing e-mails of `users` and `clients` and replaces the case-sensitive unique constraints with unique indexes on `LOWER(email)` (names kept: `uk_users_email` and `uk_clients_email`).
- `V6__add_transaction_performed_by_user.sql` creates the inactive technical user `system_migration`, adds the `performed_by_user_id` column to `transactions` as nullable, attributes the existing transactions to that user, and then makes the column `NOT NULL` with the foreign key `fk_transactions_performed_by_user`. It also aborts if a `system_migration` user already exists with unexpected data. V6 initializes the technical user's `created_at` and `updated_at` using `CURRENT_TIMESTAMP`.
- `V7__normalize_username_uniqueness.sql` lowercases and trims the existing usernames and replaces the case-sensitive unique constraint with a unique index on `LOWER(username)` (name kept: `uk_users_username`).
- `V8__harden_system_migration_user.sql` replaces the placeholder password of `system_migration` with a BCrypt hash, changes its e-mail to the reserved address `system-migration@invalid.example`, keeps the user inactive, and updates `updated_at` using `CURRENT_TIMESTAMP`.
- `V9__add_account_balance_upper_bound.sql` adds the `ck_accounts_balance_max` check constraint (`balance <= 9999999999999.99`).
- `V10__add_user_token_version.sql` adds the `token_version` column to `users` (`INTEGER NOT NULL DEFAULT 0`), the credential version carried by every JWT.
- `V11__keep_system_migration_user_inactive.sql` adds the `ck_users_system_migration_inactive` check constraint, so the `system_migration` user can never be active.
- `V12__daily_yield_processing.sql` adds the `yield_date` column to `transactions` (filled from `created_at` for the existing yields), replaces the `uk_transactions_daily_yield` index so it is based on `(account_id, yield_date)` instead of the creation time, and adds the `ck_transactions_yield_date` check constraint (a `YIELD` must have a `yield_date`, and other types must not).
- `V13__system_transaction_attribution.sql` makes `performed_by_user_id` nullable again, adds the `performed_by_system` column (`BOOLEAN NOT NULL DEFAULT FALSE`), and adds the `ck_transactions_actor` check constraint (a system transaction must be a `YIELD` with no user, and any other transaction must reference a user).
- `V14__track_daily_yield_processing.sql` adds the `last_yield_processed_date` column to `savings_accounts`, the cursor of the daily yield processing. Existing accounts start from the later of their last yield date and the day before the migration (in `America/Sao_Paulo`), so no retroactive yield is granted for the historical period.
- `V15__reserve_system_username.sql` adds the `ck_users_username_not_system` check constraint, so no user can have the reserved username `system`. The migration fails if such a user already exists.
- `V16__add_transaction_balance_after.sql` adds `balance_after` to `transactions`, backfills the running balance for existing transactions in ID order, enforces a non-null value and the `ck_transactions_balance_after_range` constraint, and creates `idx_transactions_account_id_desc` to support latest-transaction lookups.
- `V17__create_transaction_idempotency_requests.sql` creates `transaction_idempotency_requests` to persist idempotency keys per user, the request fingerprint, operation type, and resulting transaction reference; it adds foreign keys, uniqueness constraints, and checks for supported operation types and SHA-256 request hashes.
- `V18__add_created_at_index_to_transaction_idempotency_requests.sql` adds `idx_transaction_idempotency_created_at` to support efficient cleanup of expired idempotency records.
- `V19__create_audit_events.sql` creates the persistent `audit_events` table for audit records, including actor/action/target metadata, a timestamp, and the correlation ID, with database-side protection against `UPDATE`, `DELETE`, and `TRUNCATE`.
- `V20__configure_application_privileges.sql` historically established the initial table and sequence grants using the PostgreSQL role names `banking_app` (runtime) and `banking_migrator` (migration). These names are retained in the already-versioned migration to preserve its checksum. The grants run only when Flyway connects as `banking_migrator`; in new installations, which use `dovaryn_migrator`, the migration skips them with a notice. The effective runtime privilege policy is maintained by `database/callback/afterMigrate__apply_runtime_privileges.sql`, which uses the current roles `dovaryn_api` and `dovaryn_migrator`.
- `V21__allow_runtime_updates_to_checking_accounts.sql` historically grants `UPDATE` on `checking_accounts` to support Hibernate's pessimistic locking with joined inheritance. The current callback supersedes this grant and revokes it because account locking now targets only the base `accounts` table.
- `V22__allow_auditor_user_role.sql` replaces `ck_users_role` so that `users.role` also accepts `AUDITOR`.
- `V23__add_audit_events_query_indexes.sql` adds the indexes that support the audit query API (see below). It uses a plain `CREATE INDEX`, which blocks writes to `audit_events` while each index is built. The migration does not use `IF NOT EXISTS`, so the indexes cannot be pre-created `CONCURRENTLY`: it would fail with "already exists". It is intended for tables small enough to tolerate the lock.
- `V24__use_timezone_aware_timestamps.sql` converts `users.created_at`, `users.updated_at`, `transactions.created_at`, `audit_events.created_at`, and `transaction_idempotency_requests.created_at` to `TIMESTAMP(6) WITH TIME ZONE`. Legacy application timestamps are interpreted in `America/Sao_Paulo`, except for `users.created_at` of the `system_migration` technical user, which V24 initially interpreted as UTC (corrected by V26). V24 also restores `CURRENT_TIMESTAMP` defaults for new `audit_events` and `transaction_idempotency_requests` records.
- `V25__enforce_transaction_row_integrity.sql` strengthens transaction integrity at the database level. It adds `ck_transactions_amount_max` to enforce the maximum transaction amount and `ck_transactions_transfer_code` to require a transfer code for `TRANSFER_SENT` and `TRANSFER_RECEIVED` transactions while rejecting transfer codes on other transaction types. Both check constraints are added as `NOT VALID`, preserving existing rows while enforcing the rules for new or updated records. It also creates the partial unique index `uk_transactions_transfer_code_type` to prevent duplicate transfer directions for the same transfer code. Finally, it reattributes legacy yields performed by `system_migration` as system-generated transactions and strengthens `ck_transactions_actor`: yields must be attributed to the system, while all other transaction types must reference a user.
- `V26__correct_system_migration_created_at_timezone.sql` corrects the historical timezone interpretation of `users.created_at` for the `system_migration` technical user. V24 interpreted the timestamp as UTC, although the original value was generated by V6 using `CURRENT_TIMESTAMP` in a Flyway session configured for `America/Sao_Paulo`, which introduced a three-hour offset. The migration reinterprets the existing instant using the original local-time convention. It updates only `system_migration.created_at`; `updated_at` and timestamps belonging to other users remain unchanged. The update is conditional: if `system_migration` is absent, as can happen in a test database after integration-test fixture cleanup, the migration affects zero rows and completes successfully.
- `V27__make_transactions_append_only.sql` makes `transactions` append-only for every database role, including the table owner, with `BEFORE UPDATE OR DELETE` and `BEFORE TRUNCATE` triggers, the same approach V19 uses for `audit_events`. See "Append-only ledger" below.
- `V28__extend_audit_events_for_security_events.sql` adds the nullable columns `ip_address` (`INET`), `reason` (`VARCHAR(60)`), and `http_status` to `audit_events`, so existing rows are unchanged. New check constraints require `ip_address` to be a single host (`/32` or `/128`), `reason` to match `^[A-Z][A-Z0-9_]{0,59}$`, `http_status` to be between 100 and 599, and every non-`SUCCESS` event to have a `reason`. It also creates the partial index `idx_audit_events_ip_address_created_at`. The runtime privileges are granted per table, so the new columns are covered by the existing `SELECT` and `INSERT` grants.
- `V29__create_audit_event_query_snapshots.sql` creates `audit_event_query_snapshots` and `audit_event_query_snapshot_items`, which materialize the result of an audit query so its pages stay stable (see [API](API_REFERENCE.md#stable-pagination-with-audit-snapshots)). A snapshot stores the owning user, SHA-256 hashes of the filters and the sort, the number of events (at most 10,000), and its creation and expiration times. Its items hold the position of each event, as a primary key on `(snapshot_id, position)`, and a reference to the immutable `audit_events` row (`ON DELETE RESTRICT`). Items are removed with their snapshot (`ON DELETE CASCADE`). The index on `expires_at` serves the scheduled cleanup. The audit events themselves are not changed.
- `V30__simplify_audit_event_query_snapshots.sql` drops the snapshot `page_size` column (any page size can read a snapshot) and the redundant unique constraint on `(snapshot_id, audit_event_id)`, and adds the index on `(actor_user_id, created_at DESC)` that serves the limit of active snapshots per user.
- `V31__validate_transaction_row_integrity.sql` validates the `ck_transactions_amount_max` and `ck_transactions_transfer_code` constraints introduced as `NOT VALID` by V25. Before validation, existing transaction records were checked and no violations were found. Both constraints are now validated against all existing rows, while continuing to enforce the same rules on new and updated records.
- `V32__add_accounts_client_id_index.sql` creates the index `idx_accounts_client_id` on `accounts (client_id)`, which supports listing accounts belonging to a client. It uses a plain `CREATE INDEX`, which blocks writes to `accounts` while the index is built. The migration does not use `IF NOT EXISTS`, so the index cannot be pre-created `CONCURRENTLY`: it would fail with "already exists".
- `V33__add_user_identity_metadata.sql` introduces user identity metadata by adding `user_type`, `employee_id`, and `full_name` to `users`. It distinguishes HUMAN users from SYSTEM users, assigns deterministic employee IDs to existing HUMAN users, and introduces a PostgreSQL sequence and `next_employee_id()` function for generating new employee IDs. Constraints and triggers enforce identity consistency and prevent changes to immutable identity attributes. Legacy HUMAN users may temporarily have a NULL `full_name` until their records are populated. SYSTEM users must have NULL `employee_id` and `full_name`.
- `V34__require_full_name_for_human_users.sql` enforces that every HUMAN user has a non-null `full_name`, while SYSTEM users must retain NULL. It adds the check constraint as `NOT VALID` and validates it separately to reduce the impact of locking during deployment. The constraint assumes all existing HUMAN users have already been populated.
- `V35__move_application_objects_to_dovaryn_core.sql` moves the application database objects from `public` into the dedicated `dovaryn_core` schema. It moves 11 tables, the standalone `account_number_seq` sequence, `employee_id_seq` when it remains in the legacy schema, and 5 functions. It recreates `next_employee_id()` with `SECURITY DEFINER` and a pinned `search_path`, explicitly referencing `dovaryn_core.employee_id_seq`. The migration requires the target schema to exist, the executing migration user to own the source objects, and that user to have `CREATE` on the target schema.

### Schema and Migration Conventions

- Flyway connections explicitly initialize their session timezone to `America/Sao_Paulo` through the SQL callback `database/migration/afterConnect.sql`. The callback is explicitly included in the Flyway Maven Plugin configuration and in the normal test profile's callback locations. Programmatically configured Flyway instances used by specialized database tests also load the filesystem migration callbacks. This makes SQL migration timestamp handling independent of the PostgreSQL server and JVM default timezone settings. Migrations that use `CURRENT_TIMESTAMP` with timezone-naive columns must follow this explicit session-timezone convention.
- The application tables, sequences, and functions are managed in `dovaryn_core`. Flyway's `flyway_schema_history` is also stored there. In fresh databases, the Flyway Maven Plugin creates its history in the configured default schema. For existing databases, `prepare-existing-schema.sql` relocates the history table from `public` before V35 is applied.
- `beforeEachMigrate.sql` sets the migration session's `search_path` to `public, dovaryn_core`. This preserves the resolution order expected by historical migrations V1–V34, while new migrations must explicitly qualify application objects with `dovaryn_core`.
- `spring.datasource.hikari.schema` and `hibernate.default_schema` point to `dovaryn_core` for application connections. The Flyway Maven Plugin uses `dovaryn_core` through its `defaultSchema` configuration in `pom.xml`. The test profile explicitly sets `spring.flyway.default-schema=dovaryn_core` for Spring Boot-managed test migrations.
- Schema changes must be added as new versioned migrations (`V36__description.sql`, and so on). Migrations that have already been applied must not be edited, because Flyway validates their checksums, comments included. Changes to the runtime role's privilege policy belong in `database/callback/afterMigrate__apply_runtime_privileges.sql`, not in previously applied migrations.

### Index Migrations on Large Tables

Index migrations intended for large tables may require a separate deployment step to pre-create the index with `CREATE INDEX CONCURRENTLY`, avoiding the write lock of a regular index build. Concurrent index creation must run outside a transaction block. The corresponding Flyway migration should use `CREATE INDEX IF NOT EXISTS` to accept an index created beforehand.

Before relying on the existing index, verify that its definition matches the intended migration definition (for example, using `pg_get_indexdef`) and that `pg_index.indisvalid` is true. `IF NOT EXISTS` checks only the relation name; it does not validate the existing index definition. An interrupted concurrent build can leave an invalid index that the clause would silently accept. Such an index must be dropped and rebuilt before applying the migration.

---

## Flyway Execution

Local and production database migrations are executed independently of the Spring Boot API through the Flyway Maven Plugin configured in `pom.xml`.

The plugin configuration establishes:

- `defaultSchema`: `dovaryn_core`.
- `locations`: `filesystem:database/migration`.
- `callbackLocations`: `filesystem:database/migration` and `filesystem:database/callback`.
- `cleanDisabled`: `true`.

The plugin uses the migration role `dovaryn_migrator`. Its connection settings are supplied through environment variables:

- `FLYWAY_URL`: JDBC URL of the target database.
- `FLYWAY_USER`: migration database username (`dovaryn_migrator`).
- `FLYWAY_PASSWORD`: migration database password.

These settings are independent of the Spring Boot datasource configuration. The local and production application profiles use only `dovaryn_api` for runtime database operations.

Execute Flyway commands from the repository root, where the `pom.xml` and `database/` directory are available.

**Windows (PowerShell):**

```powershell
$env:FLYWAY_URL = $env:DB_LOCAL_URL
$env:FLYWAY_USER = "dovaryn_migrator"
# Provide FLYWAY_PASSWORD through the local secret configuration.

.\mvnw.cmd flyway:info
.\mvnw.cmd flyway:validate
.\mvnw.cmd flyway:migrate
```

**Linux / macOS:**

```bash
export FLYWAY_URL="$DB_LOCAL_URL"
export FLYWAY_USER=dovaryn_migrator
# Provide FLYWAY_PASSWORD through the local secret configuration.

./mvnw flyway:info
./mvnw flyway:validate
./mvnw flyway:migrate
```

For production, set `FLYWAY_URL` to the production JDBC URL and provide the production migration password through the deployment secret configuration.

> [!WARNING]
> Never use the API runtime credentials as migration credentials.

The migration operation must complete successfully, including its configured callbacks, before starting or returning the API to normal operation.

The executable API JAR does not include Flyway runtime dependencies or the migration SQL files. The migration environment must therefore have access to the project Maven configuration and the external `database/` directory.

The test dependencies retain Flyway at test scope. This allows the normal `test` profile to execute Spring Boot-managed migrations without including Flyway in the production API runtime.

---

## Database Roles and Privileges

### Schema Organization

The database uses three schemas with separate responsibilities:

- `public` is the PostgreSQL default schema and remains available for compatibility with historical migrations V1–V34. Application objects are moved out of this schema by V35. Neither `dovaryn_api` nor `PUBLIC` may create objects in it. `dovaryn_migrator` receives temporary `CREATE` access while legacy migrations still need it; this privilege is revoked automatically after V35 through the configured migration callback.
- `dovaryn_core` contains the application tables, sequences, functions, and Flyway migration history. In local and production environments, `dovaryn_migrator` owns this schema and its managed objects. The runtime role receives `USAGE` but not `CREATE`. The test profile uses `dovaryn_tester` as the schema and database owner.
- `dovaryn_admin` contains narrowly scoped administrative functions used to finalize database privileges. It is owned by the PostgreSQL administrator who runs the bootstrap script. The migration role receives `USAGE` and permission to execute the designated helper function, but cannot create objects in this schema. The runtime role and `PUBLIC` receive no access.

### Database Roles

The local and production environments use separate PostgreSQL login roles:

- `dovaryn_api` is the runtime role used by the Spring Boot application datasource. It must not own application schema objects, create objects in either `public` or `dovaryn_core`, access `dovaryn_admin`, or read Flyway migration metadata.
- `dovaryn_migrator` is the migration role used by the Flyway Maven Plugin. It applies migrations and owns the application objects and `flyway_schema_history` in `dovaryn_core`. It retains `USAGE` and `CREATE` on that schema.
- `dovaryn_tester` is the dedicated test database role used by both the application datasource and Spring Boot-managed Flyway in the test profile. It owns the test database and test schema and has the permissions required to manage integration-test fixtures.

The `scripts/db/bootstrap-roles.sql` script provisions or hardens the roles and schemas. For existing installations, it renames `banking_app` to `dovaryn_api` and `banking_migrator` to `dovaryn_migrator` when the new role names are not already present. Role renaming preserves PostgreSQL ownership and grants. If both names of a pair exist, the script aborts rather than attempting to merge their privileges.

Passwords are configured separately and are never stored in the bootstrap script.

The bootstrap provisions `dovaryn_core` and `dovaryn_admin`, configures their ownership and schema privileges, and prevents the runtime role and `PUBLIC` from creating objects in `public`. It temporarily grants `CREATE` on `public` to `dovaryn_migrator` when V35 has not yet been applied, allowing the historical migrations to execute. If V35 is already recorded as successful, the bootstrap keeps that privilege revoked.

### Runtime Privilege Policy

The runtime table, column, sequence, and function grants are applied by the Flyway SQL callback `database/callback/afterMigrate__apply_runtime_privileges.sql`.

The callback is configured in the Flyway Maven Plugin through `callbackLocations` and executes as `dovaryn_migrator` during the independent migration operation. It is not part of Spring Boot application startup.

The callback is the single source of truth for the runtime role's object privileges. It revokes existing privileges on the managed tables and sequences, removes previous column-level INSERT and UPDATE grants on `users`, and revokes previous execution privileges on `next_employee_id()`. It then applies only the explicit table, column, sequence, and function grants required by the application.

It also revokes global and schema-specific default privileges previously granted to `dovaryn_api` for objects created by `dovaryn_migrator`. Consequently, newly created tables and sequences do not automatically become accessible to the runtime role. Any new grants required by the application must be explicitly added to this callback.

After confirming that V35 has been successfully applied, the callback invokes `dovaryn_admin.revoke_migrator_create_on_public()`.

This administrative helper:

- Is owned by the PostgreSQL administrator who provisions it.
- Uses `SECURITY DEFINER` with a pinned `search_path` (`pg_catalog, pg_temp`).
- Accepts calls only when `session_user` is `dovaryn_migrator`.
- Verifies that Flyway history exists in `dovaryn_core` and records a successful V35.
- Revokes `CREATE` on `public` from `dovaryn_migrator`.
- Checks that the migration role no longer has effective `CREATE` privileges on `public`.

Only `dovaryn_migrator` receives `USAGE` on `dovaryn_admin` and `EXECUTE` on the helper. The runtime role cannot access the administrative schema or invoke the function.

The callback is executed as part of the Flyway migration operation, not during subsequent API startups. If callback execution fails, the migration command must be treated as unsuccessful for operational purposes. Do not start the API until the database state and intended runtime privileges have been verified.

### Existing Database Upgrades

For upgrades of an **existing database at V19 or later**, first take a database backup and verify that it can be restored.

Keep all application instances stopped during the database transition.

Then run the following scripts as a PostgreSQL administrator, in this order:

1. `scripts/db/bootstrap-roles.sql` provisions or renames the roles and creates the required schemas.
2. `scripts/db/transfer-existing-ownership.sql` transfers ownership of existing application tables, sequences, Flyway history, and applicable application and trigger functions to `dovaryn_migrator`.
3. `scripts/db/prepare-existing-schema.sql` moves only `flyway_schema_history` from `public` to `dovaryn_core`.

After these steps, execute the Flyway Maven Plugin from the release workspace containing the corresponding `pom.xml` and `database/` directory. Set `FLYWAY_URL`, `FLYWAY_USER`, and `FLYWAY_PASSWORD` to the target database connection and `dovaryn_migrator` credentials.

Run the migration checks and apply pending migrations:

**Windows (PowerShell):**

```powershell
.\mvnw.cmd flyway:info
.\mvnw.cmd flyway:validate
.\mvnw.cmd flyway:migrate
```

**Linux / macOS:**

```bash
./mvnw flyway:info
./mvnw flyway:validate
./mvnw flyway:migrate
```

Flyway applies V35, which moves the application objects into `dovaryn_core`. During the migration operation, the configured `afterMigrate` callback applies the runtime privileges and removes the migration role's temporary `CREATE` privilege on `public`.

Do not start the new API version until the migration command and callback have completed successfully and the post-migration checks have passed. Start the API using the `dovaryn_api` runtime credentials; migration credentials are not required by the application.

`transfer-existing-ownership.sql` supports databases at V19 or later, including databases where later migrations have already been applied. Objects introduced by later migrations are transferred when present. The script changes ownership only; it does not recreate tables or modify application data.

`prepare-existing-schema.sql` requires a successful V19 migration, rejects conflicting history tables in both schemas, and prevents execution after V35. It moves only the Flyway history table; V35 is responsible for moving the application objects.

Fresh databases do not require the ownership-transfer or schema-preparation scripts. The bootstrap provisions the required roles and schemas, and the Flyway Maven Plugin creates the migration history in `dovaryn_core`.

### Runtime Table Privileges

The following privileges apply to objects in `dovaryn_core`:

| Table                              | SELECT | INSERT | UPDATE                                                                                       | DELETE |
| ---------------------------------- | :----: | :----: | -------------------------------------------------------------------------------------------- | :----: |
| `accounts`                         | Yes    | Yes    | `balance`, `status`                                                                          | No     |
| `addresses`                        | Yes    | Yes    | `city`, `complement`, `neighborhood`, `postal_code`, `state`, `street_name`, `street_number` | No     |
| `audit_event_query_snapshot_items` | Yes    | Yes    | No                                                                                           | Yes    |
| `audit_event_query_snapshots`      | Yes    | Yes    | No                                                                                           | Yes    |
| `audit_events`                     | Yes    | Yes    | No                                                                                           | No     |
| `checking_accounts`                | Yes    | Yes    | No                                                                                           | No     |
| `clients`                          | Yes    | Yes    | `name`, `email`, `phone_number`                                                              | No     |
| `flyway_schema_history`            | No     | No     | No                                                                                           | No     |
| `savings_accounts`                 | Yes    | Yes    | `last_yield_date`, `last_yield_processed_date`                                               | No     |
| `transaction_idempotency_requests` | Yes    | Yes    | Yes                                                                                          | Yes    |
| `transactions`                     | Yes    | Yes    | No                                                                                           | No     |
| `users`                            | Yes    | Yes    | `password`, `active`, `token_version`, `updated_at`, `role`                                  | No     |

`checking_accounts` has only the `id` column, and `dovaryn_api` does not receive any `UPDATE` privilege on it. Previously, V21 granted `UPDATE` on this table because Hibernate's pessimistic lock over joined inheritance also locked the subclass table. Account locking now uses an explicit native query in `AccountRepository.lockIdByAccountNumber`, which executes `SELECT id FROM accounts WHERE account_number = :accountNumber FOR UPDATE`. The table name is unqualified on purpose: Hibernate's `default_schema` does not apply to native SQL, so the query resolves `accounts` through the connection's `search_path`, which `spring.datasource.hikari.schema` sets to `dovaryn_core`. After acquiring the lock on the base row, `AccountService` loads the polymorphic entity through `findById`. This preserves transaction-level serialization without requiring `UPDATE` on `checking_accounts`.

PostgreSQL requires `SELECT` and `UPDATE` privileges on at least one column of the table being locked by `SELECT ... FOR UPDATE`. The `balance` and `status` column grants on `accounts` satisfy this requirement. Account operations retain their existing transaction boundaries, and transfers continue to acquire account locks in deterministic account-number order.

Objects created later by `dovaryn_migrator` receive no default privileges for `dovaryn_api`. A new table or sequence is therefore closed to the runtime role until it is explicitly included in the privilege callback. Sequences backing `GENERATED ... AS IDENTITY` columns need no separate grant, because `INSERT` on the table is sufficient; standalone sequences such as `account_number_seq` do.

The callback fails the Flyway migration operation if Flyway is not connected as `dovaryn_migrator`, rather than silently skipping the privilege policy. The `test` profile does not load `database/callback`; it uses `dovaryn_tester` for both the application datasource and Spring Boot-managed Flyway so integration tests can manage their fixtures.

### Privilege Verification

The runtime and migration role separation is verified in CI by `LeastPrivilegeSmokeTests`, which migrates an empty database as `dovaryn_migrator` and checks what `dovaryn_api` can and cannot do, including that new objects are closed by default and that ledger triggers are enabled.

`RuntimePrivilegesEndToEndTests` starts the application with the datasource connected as `dovaryn_api` and Flyway as `dovaryn_migrator`. It exercises real application flows, including deposits, withdrawals, transfers, account cancellation, daily yield, password changes, user deactivation, and client and address updates. A flow that modifies a column outside the privilege policy fails with `permission denied` in CI rather than unexpectedly in production.

---

## Database Design Notes

### Naming and Mapping

- Tables use snake_case names, generally plural: `users`, `clients`, `addresses`, `accounts`, `checking_accounts`, `savings_accounts`, `transactions`, `transaction_idempotency_requests`, and `audit_events`.
- Constraints and indexes follow descriptive naming conventions: `uk_<table>_<column>` for conventional unique constraints or indexes, `fk_<table>_<reference>` for foreign keys, and `ck_<table>_<rule>` for check constraints. Composite and partial unique indexes use names that describe the enforced business rule, such as `uk_accounts_client_type_active` and `uk_transactions_daily_yield`.
- The database constraint and index names mapped to business errors are centralized in the `DatabaseConstraint` enum within the Java application code. Each name must match a constraint or index defined by a Flyway migration.
- `Account` uses joined inheritance (`CheckingAccount` and `SavingsAccount` extend it), mapped to the `accounts`, `checking_accounts`, and `savings_accounts` tables.
- Entities subject to column-level runtime UPDATE privileges use Hibernate's `@DynamicUpdate`. This makes generated UPDATE statements include only modified columns, aligning Hibernate's dirty-checking behavior with the PostgreSQL column-level grants. When adding a new mutable entity attribute or update operation, its required column privilege must also be reviewed in the runtime privilege callback.
- Application timestamps migrated by V24 use `TIMESTAMP(6) WITH TIME ZONE` in PostgreSQL and `Instant` in Java, with microsecond precision. Flyway sessions use `America/Sao_Paulo` explicitly when executing migrations. Business dates such as `yield_date` remain date-only values and must not be treated as timestamps.
- Monetary values use `BigDecimal` (`precision = 19`, `scale = 2`).
- Most entities have no public setters: `Client` and `Address` change through domain methods such as `Client.update(...)` and `Address.updateFrom(...)`. `User` changes only through its constructor, which normalizes the username and e-mail, and through `deactivate()`, `reactivate()`, and `changePassword(...)`. `deactivate()` (when the user is active) and `changePassword(...)` increment `tokenVersion`.

### Constraints, Indexes, and Integrity

- Check constraints in the database enforce a non-negative account balance, a positive transaction amount within the maximum allowed value (`9999999999999.99`), and the allowed values of state, role, account type, account status, and transaction type.
- Three partial unique indexes enforce business rules: `uk_accounts_client_type_active` (one active account of each type per client), `uk_transactions_daily_yield` (one yield per account per reference date), and `uk_transactions_transfer_code_type` (at most one transaction per transfer direction for each transfer code).
- `idx_accounts_client_id` indexes `accounts (client_id)` and serves the listing of the accounts of a client (`GET /api/v1/clients/{clientId}/accounts`). Unlike `uk_accounts_client_type_active`, which indexes only active accounts to enforce a business rule, it covers every status, including cancelled accounts.
- `audit_events` has indexes for the audit query filters. Each one ends with the same sort keys as the default listing (`created_at DESC, id DESC`), so the first page is read straight from the index: `idx_audit_events_created_at`, `idx_audit_events_event_type_created_at`, and `idx_audit_events_outcome_created_at`. `idx_audit_events_actor_username_prefix` indexes `lower(actor_username)` with `text_pattern_ops` and serves the case-insensitive prefix search of `actorUsername`; substring search is not supported because it would need the `pg_trgm` extension, and creating an extension requires privileges that `dovaryn_migrator` does not have. `idx_audit_events_entity` and `idx_audit_events_actor` (from V19) serve lookups by affected entity and by actor ID. `idx_audit_events_ip_address_created_at` (from V28) is a partial index on `ip_address` and `created_at DESC`, for investigations such as "what did this IP do"; the audit query API does not filter by IP address.
- The snapshot tables are auxiliary data and are not append-only: the runtime role can `SELECT`, `INSERT`, and `DELETE` them, but not `UPDATE` them. Expired snapshots are deleted by a scheduled job (see [Operations](OPERATIONS.md)).
- `Transaction` has a `transaction_code` column (UUID, not null, not updatable) with the `uk_transactions_code` unique constraint, used as its public identifier.
- `Transaction` also has a `transfer_code` column (UUID, nullable, not updatable). It is filled only for `TRANSFER_SENT` and `TRANSFER_RECEIVED`, and both rows of a transfer share the same value. The `ck_transactions_transfer_code` check constraint requires a non-null value for transfer transactions and rejects it for other transaction types. The `uk_transactions_transfer_code_type` partial unique index prevents duplicate transactions of the same direction for a given transfer code. These database guarantees do not require both transfer directions to exist.
- The `ck_transactions_actor` check constraint enforces transaction actor attribution. `YIELD` transactions must have `performed_by_system = TRUE` and `performed_by_user_id = NULL`. All other transaction types must have `performed_by_system = FALSE` and a non-null `performed_by_user_id`. During V25, legacy yield transactions attributed to `system_migration` were reclassified as system-generated transactions.
- **Append-only ledger.** `trg_transactions_no_update_delete` and `trg_transactions_no_truncate` reject `UPDATE`, `DELETE`, and `TRUNCATE` on `transactions` for every role, so an accidental statement by the table owner or an administrator cannot rewrite financial history. A superuser can still bypass triggers deliberately. A migration that must correct ledger rows has to say so explicitly and restore the protection before it ends: `ALTER TABLE dovaryn_core.transactions DISABLE TRIGGER trg_transactions_no_update_delete;`, the corrective statements, then `ALTER TABLE dovaryn_core.transactions ENABLE TRIGGER trg_transactions_no_update_delete;`. Flyway runs each migration in a transaction, so a failure rolls the `DISABLE` back too. Tests that need to remove ledger rows use `LedgerTestCleaner`, which does the same inside one transaction.

### Concurrency and Transactions

- Concurrency is handled with pessimistic locking. `AccountRepository.lockIdByAccountNumber` executes a native `SELECT ... FOR UPDATE` against the base `accounts` table, and `AccountService` loads the corresponding polymorphic entity after acquiring the lock. Account locking methods require an existing transaction (`Propagation.MANDATORY`), so a lock cannot be acquired and released outside the operation that needs it. Transfers acquire locks in deterministic account-number order to avoid deadlocks.
- User operations use the same mechanism: `UserRepository.findByIdForUpdate` locks the row on deactivation, reactivation, and password change. Deactivating an `ADMIN` also locks every active admin before the last-admin check, so concurrent deactivations always leave at least one active administrator.
- Open Session in View is disabled (`spring.jpa.open-in-view=false`). Account queries that need the client use `JOIN FETCH` to avoid lazy loading outside a transaction.
- Read operations in the services run with `@Transactional(readOnly = true)`, while operations that change data use regular transactions.
- For clients, the transaction boundary is in `ClientPersistenceService`: `ClientService` resolves the address first and only then calls it, so the transaction covers just the persistence work.
