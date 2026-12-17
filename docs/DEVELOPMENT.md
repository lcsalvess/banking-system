# Development Guide

## Prerequisites

- Java 21
- PostgreSQL 18 (reference version)
- Maven (or the included Maven Wrapper)
- Git

PostgreSQL 18 is the reference version for local development and the full CI quality checks. The CI pipeline also runs compatibility tests against PostgreSQL 19, but Checkstyle, SpotBugs, and JaCoCo quality checks are skipped for that compatibility run.

## Configuration

### 1. Create the databases

Create the empty databases. Flyway creates and manages the application schema on the first startup.

```sql
CREATE DATABASE dovaryn_local;
CREATE DATABASE dovaryn_test;
```

#### Provision the local application and migration roles

From the repository root, run `scripts/db/bootstrap-roles.sql` as a PostgreSQL administrator against the `dovaryn_local` database.

The script creates or hardens the login roles `dovaryn_api` and `dovaryn_migrator`. For existing installations, it renames the legacy roles `banking_app` and `banking_migrator` in place when their new names are not already present. Role renaming preserves existing PostgreSQL ownership and grants.

The bootstrap also provisions the schemas:

- `dovaryn_core`, owned by `dovaryn_migrator`, for application tables, sequences, functions, and Flyway migration history.
- `dovaryn_admin`, owned by the PostgreSQL administrator executing the script, for the restricted administrative helper used to finalize privileges.

The runtime role receives `USAGE` on `dovaryn_core`, but cannot create objects there. Neither `dovaryn_api` nor `PUBLIC` may create objects in `public`. The migration role receives temporary `CREATE` access to `public` while historical migrations V1–V34 still require it. This privilege is revoked automatically after V35 succeeds.

The script intentionally does not set or store passwords.

If `psql` is installed and available in `PATH`, run:

```powershell
psql -h localhost -U postgres -d dovaryn_local -v ON_ERROR_STOP=1 -f scripts/db/bootstrap-roles.sql
```

Alternatively, in pgAdmin, connect to `dovaryn_local` as a PostgreSQL administrator, open **Query Tool**, paste the full contents of `scripts/db/bootstrap-roles.sql`, and execute it.

Run this bootstrap script before the first application startup. It is safe to rerun for the same roles; existing passwords are not changed by the script. When V35 has already been applied successfully, rerunning the bootstrap keeps the migration role's `CREATE` privilege on `public` revoked.

Set passwords separately and securely. For example, use pgAdmin's login-role properties, or connect with `psql` as an administrator and run `\password dovaryn_api` and `\password dovaryn_migrator` to set them through password prompts. Do not put real passwords in this script or commit them to source control.

#### Preparing an existing application database

For an **existing application database using the legacy schema layout**, with Flyway V19 or later successfully applied, prepare the database before starting the application version containing V35.

First, take a database backup and verify that it can be restored. Then run the following scripts as a PostgreSQL administrator, against the existing application database, in this order:

1. `scripts/db/bootstrap-roles.sql` provisions or renames the roles and creates the required schemas.
2. `scripts/db/transfer-existing-ownership.sql` transfers ownership of existing application tables, sequences, Flyway history, and applicable functions to `dovaryn_migrator`.
3. `scripts/db/prepare-existing-schema.sql` moves the Flyway history table from `public` to `dovaryn_core`.

The scripts must complete successfully before deploying or starting the application version containing V35.

If `psql` is available, run:

```powershell
psql -h localhost -U postgres -d dovaryn_local -v ON_ERROR_STOP=1 -f scripts/db/bootstrap-roles.sql

psql -h localhost -U postgres -d dovaryn_local -v ON_ERROR_STOP=1 -f scripts/db/transfer-existing-ownership.sql

psql -h localhost -U postgres -d dovaryn_local -v ON_ERROR_STOP=1 -f scripts/db/prepare-existing-schema.sql
```

Alternatively, connect to the existing application database as a PostgreSQL administrator in pgAdmin, open **Query Tool**, paste and execute the full contents of each script in the same order.

`transfer-existing-ownership.sql` is idempotent and supports legacy databases at V19 or later, including databases where later migrations have already been applied. Objects introduced by later migrations are transferred when present. The script changes ownership only; it does not recreate tables or modify application data. It refuses to run against `dovaryn_test` and `dovaryn_privilege_test`.

`prepare-existing-schema.sql` requires a successful V19 migration, rejects conflicting Flyway history tables in both schemas, and prevents execution after V35. It moves only the Flyway history table; V35 is responsible for moving the application tables, sequences, and functions.

Do not run the ownership-transfer or schema-preparation scripts against a new, empty database or a test database.

For a **fresh local installation**, only the bootstrap script is required before startup. Flyway creates its history in `dovaryn_core`, applies the historical migrations, and V35 moves the application objects from `public` into `dovaryn_core`. The callback then removes the migration role's temporary `CREATE` privilege on `public`.

For the complete database design, migration history, role privileges, and upgrade procedure, see the [Database Documentation](DATABASE.md).

### 2. Choose the Spring profile

Set the `SPRING_PROFILES_ACTIVE` environment variable to select the active profile.

| Profile | Database | Swagger UI / OpenAPI | Admin bootstrap required |
|---------|----------|----------------------|--------------------------|
| `local` | `DB_LOCAL_URL` | Enabled | No |
| `prod` | `DB_PROD_URL` | Disabled | Yes |
| `test` | `DB_TEST_URL` | Disabled | No |

The `local` profile is intended for development, `prod` for production deployments, and `test` for automated tests.

The base `application.properties` file contains shared configuration, while database connection details and credentials are provided by the profile-specific configuration files.

The `bootstrap.admin.required` property defaults to `true`; only `local` and `test` disable this requirement.

Use the `local` profile for development.

### 3. Configure environment variables

The following table lists the environment variables required by each profile.

| Variable | Required | Description |
|------------------------------------|-------------|--------------------------------------------------------------------------------------------|
| `SPRING_PROFILES_ACTIVE` | No | Active profile (`local`, `prod`, or `test`) |
| `DB_LOCAL_URL` | Local | JDBC URL of the local PostgreSQL database |
| `DB_LOCAL_USERNAME` | Local | Local runtime datasource username (`dovaryn_api`) |
| `DB_LOCAL_PASSWORD` | Local | Local runtime datasource password |
| `DB_LOCAL_MIGRATOR_USERNAME` | Local | Local Flyway migration username (`dovaryn_migrator`) |
| `DB_LOCAL_MIGRATOR_PASSWORD` | Local | Local Flyway migration password |
| `DB_PROD_URL` | Production | JDBC URL of the production PostgreSQL database |
| `DB_PROD_USERNAME` | Production | Production runtime datasource username (`dovaryn_api`) |
| `DB_PROD_PASSWORD` | Production | Production runtime datasource password |
| `DB_PROD_MIGRATOR_USERNAME` | Production | Production Flyway migration username (`dovaryn_migrator`) |
| `DB_PROD_MIGRATOR_PASSWORD` | Production | Production Flyway migration password |
| `DB_TEST_URL` | Test | JDBC URL of the PostgreSQL test database |
| `DB_TEST_USERNAME` | Test | Test database username (`dovaryn_tester`), used by both the application datasource and Flyway |
| `DB_TEST_PASSWORD` | Test | Test database password, used by both the application datasource and Flyway |
| `JWT_SECRET` | Yes | Base64-encoded secret used to sign JWTs, with at least 256 bits of key material |
| `AUDIT_PSEUDONYMIZATION_KEY_LOCAL` | Local | Base64-encoded secret for audit username pseudonymization (at least 256 bits) |
| `AUDIT_PSEUDONYMIZATION_KEY_PROD` | Production | Base64-encoded secret for audit username pseudonymization (at least 256 bits) |
| `AUDIT_PSEUDONYMIZATION_KEY_TEST` | Test | Base64-encoded secret for audit username pseudonymization (at least 256 bits) |
| `ADMIN_FULL_NAME` | Conditional | Full name of the initial administrator |
| `ADMIN_USERNAME` | Conditional | Username of the initial administrator |
| `ADMIN_EMAIL` | Conditional | Email address of the initial administrator |
| `ADMIN_PASSWORD` | Conditional | Password of the initial administrator |
| `PROXY_IP_HEADER` | No | Header with the original client IP behind a reverse proxy (for example, `X-Forwarded-For`) |
| `TRUSTED_PROXIES` | No | Regular expression with the IPs of the trusted proxies; without it the header is ignored |

`Local`, `Production`, and `Test` indicate that the corresponding variables are required when running with that profile.

Each profile requires its corresponding audit pseudonymization key. The key must be Base64-encoded and contain at least 32 decoded bytes (256 bits). Use a different randomly generated key for each environment, and do not reuse `JWT_SECRET`.

Keep each key stable to preserve consistent pseudonyms across audit events. Rotating the key changes the pseudonyms generated for subsequent events; existing append-only audit records are not rewritten. Never commit local or production keys to source control. The test key configured in CI is a public test-only fixture and must never be reused outside automated tests.

`Conditional` means these variables are required only when no `ADMIN` account exists and `bootstrap.admin.required=true`. When bootstrap is optional, they may be omitted.

The application and Flyway use separate database credentials in the `local` and `prod` profiles.

- `DB_LOCAL_USERNAME` and `DB_LOCAL_PASSWORD`, or their `DB_PROD_*` equivalents, identify the runtime database user (`dovaryn_api`). This user performs application operations and should receive only the table, column, sequence, and function privileges required by the application. It should not own database objects or have privileges to change the database schema.
- `DB_LOCAL_MIGRATOR_USERNAME` and `DB_LOCAL_MIGRATOR_PASSWORD`, or their `DB_PROD_MIGRATOR_*` equivalents, identify the Flyway migration user (`dovaryn_migrator`). This user applies schema migrations and owns the application objects managed by Flyway in `dovaryn_core`. It has `USAGE` and `CREATE` on that schema. Its temporary `CREATE` privilege on `public` is removed automatically after V35.
- In the `test` profile, `DB_TEST_USERNAME` and `DB_TEST_PASSWORD` are used by both the application datasource and Flyway. The dedicated `dovaryn_tester` role owns the test database and the schema created by Flyway. A separate migration user is not required.

The shared `spring.flyway.url` property uses `${spring.datasource.url}`, so Flyway connects to the same database configured for the application datasource. Each profile supplies its own database credentials.

Before starting the application in `local` or `prod`, provision the roles and schemas with `scripts/db/bootstrap-roles.sql`, set both role passwords securely, and configure all database environment variables required by the selected profile.

For an existing database using the legacy schema layout, also complete the ownership-transfer and schema-preparation steps described in [Preparing an existing application database](#preparing-an-existing-application-database) before starting the new application version.

After each successful Flyway `migrate` operation, Flyway executes the callback `db/callback/afterMigrate__apply_runtime_privileges.sql` as `dovaryn_migrator` in the `local` and `prod` profiles. The callback applies the runtime role's explicit table, column, sequence, and function privileges. It also removes default privileges that could otherwise expose newly created tables, sequences, or functions to the runtime role or `PUBLIC`.

After confirming that V35 has been successfully applied, the callback invokes the restricted administrative helper in `dovaryn_admin` to revoke the migration role's temporary `CREATE` privilege on `public`. This happens automatically; no separate post-migration administrator action is required.

If Flyway connects as any user other than `dovaryn_migrator`, the callback fails with an explicit error instead of silently applying an incomplete privilege policy. Verify the migration credentials for the active profile if this happens.

The `test` profile does not load the `db/callback` privilege callback. It uses the test database credentials for both Flyway and the application datasource, keeping test fixture permissions separate from local and production privileges.

#### Flyway session timezone

Flyway connections explicitly initialize their session timezone to `America/Sao_Paulo` through the SQL callback `afterConnect.sql`, located in `src/main/resources/db/migration`:

```sql
-- Initialize every Flyway connection with the business timezone.
SET TIME ZONE 'America/Sao_Paulo';
```

Because `callbackLocations` is not explicitly configured, Flyway automatically discovers callbacks in its configured migration locations. All Flyway configurations in this project include `classpath:db/migration`, allowing both Spring Boot-managed and programmatically configured instances to discover this callback.

This ensures consistent SQL migration timestamp handling independently of the PostgreSQL server and JVM default timezone settings.

Migrations that use `CURRENT_TIMESTAMP` with `TIMESTAMP WITHOUT TIME ZONE` columns, or that interpret legacy timezone-naive timestamps, must follow this explicit session-timezone convention.

Do not rely on the PostgreSQL server timezone or the JVM default timezone as an implicit substitute for this configuration.

Database passwords must be provided through environment variables or the run configuration and must not be committed to source control.

#### Initial administrator bootstrap

The initial administrator bootstrap checks for an active `ADMIN` account before proceeding:

- If at least one active administrator exists, bootstrap is skipped.
- If administrator accounts exist but none are active, application startup fails in every profile. Administrator access must be restored using the documented recovery procedure. The application does not automatically create another administrator in this situation.
- If no administrator account exists, the initial administrator is created when all four `ADMIN_FULL_NAME`, `ADMIN_USERNAME`, `ADMIN_EMAIL`, and `ADMIN_PASSWORD` variables are configured. The supplied credentials are validated using the same rules applied to regular user creation.

When no administrator account exists and the required credentials are missing or blank, the application logs a warning and continues starting in the `local` and `test` profiles, where bootstrap is optional. In other profiles, including `prod`, startup fails because administrator bootstrap is required.

`ADMIN_PASSWORD` must satisfy the same password policy used for user creation, including complexity and size limits.

The initial administrator can manage users but cannot operate on clients, accounts, or transactions. Create an `EMPLOYEE` user to perform those operations. See the [API examples](API.md#examples).

Generate a suitable JWT secret with:

```bash
openssl rand -base64 32
```

The JWT lifetime (`core.security.jwt.expiration`, in seconds) and issuer (`core.security.jwt.issuer`) are defined in `application.properties`. The signing secret is provided through the `JWT_SECRET` environment variable.

Generate a separate audit pseudonymization key. Do not reuse the JWT secret.

**Windows (PowerShell):**

```powershell
$bytes = [byte[]]::new(32)
[System.Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
[Convert]::ToBase64String($bytes)
```

Store the generated value in the environment-specific secret configuration.

### 4. Additional configuration

The daily yield job runs at 00:05 by default, using the cron expression `0 5 0 * * *`. To change the schedule, configure `core.yield.daily.cron` with a Spring cron expression.

The job uses the `America/Sao_Paulo` time zone.

The transaction idempotency cleanup runs daily at 03:30 by default, using the Spring cron expression configured by `core.transaction.idempotency.cleanup-cron`. Its time zone is `America/Sao_Paulo`.

The retention period is configured by `core.transaction.idempotency.retention-days` and defaults to 7 days. Expired records are also cleaned up asynchronously after application startup, so cleanup missed while the application was offline does not have to wait until the next scheduled run.

Balance reconciliation runs daily at 03:00 by default, using the Spring cron expression configured by `core.balance.reconciliation.cron`. Its time zone is `America/Sao_Paulo`. The job checks account balances against the latest transaction snapshots and detects breaks in the historical balance chain. It is diagnostic only and does not modify balances or transaction history. It also runs asynchronously after application startup, except in the `test` profile.

Expired audit query snapshots are deleted every 5 minutes by default, using the Spring cron expression configured by `core.audit.snapshot.cleanup-cron`. Its time zone is `America/Sao_Paulo`. A snapshot expires 15 minutes after its creation, and queries ignore expired snapshots even before the cleanup removes them. The `test` profile disables the schedule (`-`).

The base URLs for the address lookup providers are defined in `application.properties`:

- `external.address.viacep.base-url`
- `external.address.brasilapi.base-url`

## Running

Clone the repository:

```bash
git clone https://github.com/lcsalvess/dovaryn.git
cd dovaryn
```

### Linux / macOS

Set the active profile and start the application:

```bash
export SPRING_PROFILES_ACTIVE=local
./mvnw spring-boot:run
```

### Windows (PowerShell)

Set the active profile and start the application:

```powershell
$env:SPRING_PROFILES_ACTIVE = "local"
.\mvnw.cmd spring-boot:run
```

The API will be available at:

`http://localhost:8080`

## API Documentation

With the application running under the `local` profile, open Swagger UI at:

`http://localhost:8080/swagger-ui/index.html`

Use the **Authorize** button and enter the JWT returned by `/api/v1/auth/login` to call protected endpoints.

In the `prod` profile, and when no profile is active, the OpenAPI documentation and Swagger UI are disabled.

For request examples, see the [API reference](API.md).

## Testing

The test suite runs against PostgreSQL using the `test` profile and the `dovaryn_test` database. Flyway applies the same migrations used by the application, and Hibernate validates the resulting schema.

The Spring Boot-managed Flyway instance in the `test` profile includes `classpath:db/migration`, allowing Flyway to discover `afterConnect.sql`. Consequently, test migrations use the same explicit `America/Sao_Paulo` session timezone.

For a fresh local setup, create a dedicated database role for tests and make it the owner of `dovaryn_test`. Run the following commands as a PostgreSQL administrator, replacing the example password with a secure local value:

```sql
CREATE ROLE dovaryn_tester LOGIN PASSWORD 'replace-with-a-local-secret';
ALTER DATABASE dovaryn_test OWNER TO dovaryn_tester;
```

On the first test startup, Flyway creates `dovaryn_core` using the `dovaryn_tester` connection. The test role therefore owns the test schema and can apply migrations and manage integration-test fixtures.

Configure the test environment variables as follows, replacing the example password with the password configured for `dovaryn_tester`.

Also configure `AUDIT_PSEUDONYMIZATION_KEY_TEST` with a separately generated Base64 key containing at least 32 decoded bytes. Provide it through the environment or IDE run configuration. Do not commit its value.

**Windows (PowerShell):**

```powershell
$env:DB_TEST_URL = "jdbc:" + "postgresql://localhost:5432/dovaryn_test"
$env:DB_TEST_USERNAME = "dovaryn_tester"
$env:DB_TEST_PASSWORD = "your-local-password"
```

**Linux / macOS:**

```bash
DB_PROTOCOL="postgresql"
export DB_TEST_URL="jdbc:${DB_PROTOCOL}://localhost:5432/dovaryn_test"
export DB_TEST_USERNAME=dovaryn_tester
export DB_TEST_PASSWORD=your-local-password
```

The `test` profile uses `DB_TEST_USERNAME` and `DB_TEST_PASSWORD` for both the application datasource and Flyway. The role must be able to apply migrations and clean up integration-test fixtures. Do not use the runtime `dovaryn_api` credentials, whose production-style grants intentionally prohibit physical deletion from business tables and transaction history.

The GitHub Actions workflow uses a dedicated `dovaryn_tester` user and a separate `dovaryn_test` database. The `afterMigrate__apply_runtime_privileges.sql` privilege callback is not loaded in the `test` profile, keeping test fixture permissions separate from local and production privileges. The `afterConnect.sql` callback remains available through `classpath:db/migration`.

The runtime role's least-privilege grants are verified by `LeastPrivilegeSmokeTests`, and the application flows are exercised under that role by `RuntimePrivilegesEndToEndTests`. Both run only when the `PRIVILEGE_TEST_*` environment variables are set. The `least-privilege` job in GitHub Actions configures them.

`LeastPrivilegeSmokeTests` does not start the Spring application context. It creates Flyway instances programmatically to migrate the privilege-test database and verify the runtime role's permissions. These configurations include `classpath:db/migration` and do not define separate `callbackLocations`. Therefore, Flyway automatically discovers `afterConnect.sql` and initializes the migration connections with `America/Sao_Paulo`, following the same convention as the Spring Boot-managed migrations.

`RuntimePrivilegesEndToEndTests` starts the full application with the datasource connected as `dovaryn_api` and Flyway as `dovaryn_migrator`.

For local execution, create an empty `dovaryn_privilege_test` database. Run `scripts/db/bootstrap-roles.sql` as a PostgreSQL administrator against that database, then set the passwords for `dovaryn_migrator` and `dovaryn_api` to match the corresponding `PRIVILEGE_TEST_*` environment variables. The tests apply the database migrations themselves. `dovaryn_api` has no `DELETE` privilege, so the end-to-end test leaves its fixtures in the database (with identifiers unique per run); use a throwaway database.

Run the following commands from the repository root, in this order. The smoke test verifies the migrations from an empty database, so it must run before the end-to-end test, which leaves the database migrated:

#### Linux / macOS / Git Bash

```bash
PRIVILEGE_DB_PROTOCOL="postgresql"
export PRIVILEGE_TEST_DB_URL="jdbc:${PRIVILEGE_DB_PROTOCOL}://localhost:5432/dovaryn_privilege_test"
export PRIVILEGE_TEST_MIGRATOR_USER=dovaryn_migrator
export PRIVILEGE_TEST_MIGRATOR_PASSWORD=...
export PRIVILEGE_TEST_APP_USER=dovaryn_api
export PRIVILEGE_TEST_APP_PASSWORD=...

./mvnw test -Dtest=LeastPrivilegeSmokeTests
./mvnw test -Dtest=RuntimePrivilegesEndToEndTests
```

### Running the tests

#### Linux / macOS

```bash
./mvnw verify
```

#### Windows (PowerShell)

```powershell
.\mvnw.cmd verify
```

Tests require a local PostgreSQL instance and the `DB_TEST_URL`, `DB_TEST_USERNAME`, `DB_TEST_PASSWORD`, `JWT_SECRET`, and `AUDIT_PSEUDONYMIZATION_KEY_TEST` environment variables. The `test` profile obtains its database connection details from these environment variables through `application-test.properties`.

### Test coverage

The test suite contains more than 450 test methods, including parameterized tests, and covers the following areas:

- **Service unit tests** using JUnit and Mockito for accounts, clients, persistence operations, transactions, daily yield processing, users, password changes, logout, JWTs, authentication, user details loading, address resolution, and address provider orchestration.
- **Daily yield processing tests** for scheduler batching, retries, per-account failure isolation, chronological catch-up, interrupted runs, asynchronous startup recovery, executor hand-off, and the default dedicated thread.
- **Concurrency integration tests** (`TransactionConcurrencyTests`) against PostgreSQL. These cover concurrent withdrawals that must not overdraw an account, deposits that must not be lost, mixed deposits and withdrawals, opposite transfers without deadlocks, multiple transfers into the same account, transfers constrained by available balance, concurrent daily yield processing, and account cancellation racing with deposits. The class also checks start-of-day balance calculations and recovery of pending yield dates with compounded yields.
- **User integration tests** against PostgreSQL. `PasswordChangeIntegrationTests` covers password changes, login using the new password, token revocation after password changes, validation failures, deactivated users, tokens remaining revoked after reactivation, and concurrent password changes. `UserDeactivationConcurrencyTests` verifies that concurrent administrator deactivations leave one active administrator and that simultaneous duplicate deactivations are idempotent. `UserRoleChangeConcurrencyTests` verifies that administrators demoting each other concurrently never leave the system without an active administrator, and covers self role change rejection, token revocation, and the audit event with the previous and new role.
- **Transaction idempotency tests** against PostgreSQL and unit tests. `IdempotencyIntegrationTests` covers repeated requests, replay of the original result, conflicts when a key is reused with different data, rollback behavior, and concurrent requests. `IdempotencyCleanupIntegrationTests` verifies retention cleanup against PostgreSQL. `IdempotencyCleanupStartupRecoveryTests` verifies asynchronous startup scheduling, cleanup execution, and handling of unexpected failures.
- **Database tests** (`DatabaseLockTimeoutTests`) for lock timeouts applied to pooled connections and the maximum balance constraint. `ReservedUsernameConstraintTests` verifies that PostgreSQL rejects reserved usernames regardless of case and accepts names that merely contain the reserved term.
- **Specification integration tests** (`AccountSpecificationsIntegrationTests`) against PostgreSQL. They cover the isolation of a client's accounts from other clients, the filters by type and status and their combination, the page count, and sorting by `type` on the joined-inheritance `Account` entity.
- **Security tests** for JWT generation and validation, secret and issuer validation, token expiration, credential version, malformed version claims, public routes, token validation, method security, Actuator access, public liveness and readiness probes, correlation IDs on error responses, and the authentication entry point.
- **Login rate-limiting tests** at three levels. Unit tests for the protection service cover IP token consumption and refill, malformed IPs, attempt counting per username and IP and per username, lock expiry without extension, window reset, successful-login reset, attempt cancellation, isolation between IPs and users, `Retry-After` rounding, metrics, and parallel requests that must not exceed the limit. Unit tests for `AuthenticationService`, the global exception handler, and `LoginRateLimitProperties` cover the rejection path, the `429` response with `Retry-After`, and configuration validation. `AuthenticationControllerTests` exercises the limits end to end against PostgreSQL, including that a legitimate user can still sign in from another IP while an attacker's IP is locked.
- **Controller tests** using `MockMvc` for clients, accounts, the accounts of a client, transactions, and authentication. They include account number and digit validation, transaction lookup by public transaction code, invalid UUID handling, password changes, and logout with token revocation.
- **Provider client tests** for ViaCEP and Brasil API using a local HTTP server. These cover response mapping, postal codes not found, invalid responses, error statuses, timeouts, and unreachable providers.
- **JSON coercion tests** that import `JacksonConfig` into a controller test slice and verify that wrongly typed fields are rejected.
- **Validation tests** for CPF, account numbers, account digits, password size in bytes, password complexity (including passwords containing line breaks), and reserved usernames.
- **Correlation ID filter tests** for ID generation, reuse, lowercase normalization, rejection of non-canonical values, and MDC cleanup.
- **Other unit tests** for the global exception handler, database constraint mapping, pagination tie-breakers, the administrator bootstrap runner, and application startup.

The tests use the `test` Spring profile and the `dovaryn_test` database. They do not use an in-memory substitute for PostgreSQL.
