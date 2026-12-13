# Dovaryn Banking Platform

[![Tests](https://github.com/lcsalvess/banking-system/actions/workflows/tests.yml/badge.svg?branch=master)](https://github.com/lcsalvess/banking-system/actions/workflows/tests.yml)
[![CodeQL](https://github.com/lcsalvess/banking-system/actions/workflows/codeql.yml/badge.svg?branch=master)](https://github.com/lcsalvess/banking-system/actions/workflows/codeql.yml)
[![OWASP Dependency-Check](https://github.com/lcsalvess/banking-system/actions/workflows/dependency-check.yml/badge.svg?branch=master)](https://github.com/lcsalvess/banking-system/actions/workflows/dependency-check.yml)
[![Security](https://github.com/lcsalvess/banking-system/actions/workflows/security.yml/badge.svg?branch=master)](https://github.com/lcsalvess/banking-system/actions/workflows/security.yml)

## About

**Dovaryn Banking Platform** is a RESTful banking backend built with Java 21, Spring Boot, and PostgreSQL. It provides financial operations, user and client management, authentication and authorization, audit capabilities, external service integration, observability, and automated testing.

The platform follows a modular architecture with a focus on practical backend engineering principles, including separation of responsibilities, business rule enforcement, transactional consistency, database integrity, secure API design, concurrency control, and maintainable software architecture.

Originally developed as a pure Java application, Dovaryn evolved into a modular Spring Boot platform, progressively incorporating persistence, security, validation, external integrations, observability, and automated testing.

The project explores software engineering practices through the development of a realistic banking backend, emphasizing reliability, security, architectural boundaries, and data consistency.

---

## Technologies

| Technology           | Version | Description                                                                 |
|----------------------|---------|-----------------------------------------------------------------------------|
| Java                 | 21      | Programming language                                                        |
| Spring Boot          | 4.2.0   | Backend framework                                                           |
| Spring Web MVC       | -       | REST API development                                                        |
| Spring RestClient    | -       | HTTP communication with external APIs                                       |
| Bean Validation      | -       | Request and parameter validation                                            |
| Spring Data JPA      | -       | Data access and persistence                                                 |
| Hibernate            | -       | JPA implementation and ORM                                                  |
| Spring Security      | -       | Authentication and authorization                                            |
| Spring Events        | -       | Decoupled operation logging                                                 |
| Spring Scheduling    | -       | Scheduled yield processing, balance reconciliation, and idempotency cleanup |
| Spring Boot Actuator | -       | Health, info, metrics, and probes                                           |
| Micrometer           | -       | Metrics and observability                                                   |
| JWT (JJWT)           | 0.13.0  | Stateless authentication                                                    |
| BCrypt               | -       | Password hashing                                                            |
| PostgreSQL           | 18      | Relational database                                                         |
| Flyway               | -       | Versioned database migrations                                               |
| springdoc-openapi    | 3.2.1   | OpenAPI / Swagger UI documentation                                          |
| Maven                | -       | Dependency management and build                                             |
| JUnit                | 6       | Unit and integration testing                                                |
| Mockito              | 5       | Mocking for tests                                                           |

---

## Architecture

Dovaryn follows a modular layered architecture with clear separation between HTTP endpoints, business logic, persistence, security, and external integrations.

The architecture emphasizes explicit dependency boundaries, maintainable modules, and separation between application concerns.

For the package structure, request flow, and architectural details, see the [Architecture Documentation](docs/ARCHITECTURE.md).

---

## Features

### Authentication and Security

- **Authentication and authorization** with JWT and role-based access: `ADMIN` manages users and metrics, `EMPLOYEE` operates clients, accounts, and transactions, and `AUDITOR` reads the audit trail.
- **Password change**: any authenticated user can change their own password, revoking every previously issued token.
- **Logout**: authenticated users can log out, immediately invalidating previously issued tokens across every session.
- **Password policy**: new passwords must include uppercase and lowercase letters, a digit, and a special character, in addition to the character and UTF-8 byte limits.
- **Token revocation**: every JWT carries a credential version (`tv` claim) checked against the database, so tokens stop working after a password change, user deactivation, role change, or logout.
- **Login rate limiting**: limits login requests per IP and temporarily blocks a username per client IP, and globally at a higher threshold, after repeated failed attempts, returning `429 Too Many Requests` with a `Retry-After` header.
- **Sensitive data protection**: the CPF is masked in every client response.

### User and Client Management

- **User management**: user creation with role assignment, paginated listing with filters, deactivation and reactivation, role changes (an administrator cannot change their own role), and secure password storage using BCrypt.
- **Client management**: registration, listing, lookup, and partial updates (`PATCH`), including address data.
- **Identity normalization**: usernames and e-mails are trimmed and lowercased, so `Admin` and `admin` are the same user and e-mail uniqueness is case-insensitive.
- **Internal address lookup**: client creation and address updates resolve postal codes using ViaCEP, with BrasilAPI as a fallback provider.
- **Provider response validation**: addresses returned by external providers are validated before being used.

### Accounts and Financial Operations

- **Account management**: checking and savings accounts, with generated account numbers and check digits, and listing of a client's accounts filtered by type and status.
- **Transactions**: deposits, withdrawals, transfers between accounts, transaction history per account, and lookup by public identifier.
- **Transaction idempotency**: a required `Idempotency-Key` UUID prevents duplicate financial operations on retries and allows the original result to be recovered.
- **Idempotency cleanup**: removes expired idempotency records daily at 03:30 (`America/Sao_Paulo`) and after application startup, recovering cleanup missed while the application was offline (7-day retention by default).
- **Public transaction identifier**: every transaction has a UUID (`transactionCode`) exposed in responses, while the internal database ID is never returned.
- **Transfer traceability**: the two transactions of a transfer share a `transferCode`, so both legs can be correlated.
- **Transaction actor attribution**: every transaction records who performed it: the authenticated user for API operations (`performed_by_user_id`, including both legs of a transfer), or the system for automatic yields (`performed_by_system`).
- **Concurrency control**: pessimistic row locking (`SELECT ... FOR UPDATE`) on every operation that changes a balance or an account status, with a fixed lock order in transfers to avoid deadlocks.
- **Automatic savings yield**: a scheduled job credits a compounded daily yield to savings accounts, catching up on missed days after downtime and recovering pending days at startup.
- **Balance reconciliation**: a scheduled read-only check detects and logs differences between account balances and transaction balance snapshots.
- **Account cancellation** with balance and status validation, safe against concurrent deposits.

### Audit and Observability

- **Audit trail**: an append-only `audit_events` table, protected by database triggers, records business operations in the same transaction as the change, plus login events and the HTTP outcome of relevant requests, with client IP, reason, and HTTP status. `AUDITOR` users query it through `GET /api/v1/audit-events`. Paging uses a short-lived snapshot (`X-Audit-Snapshot` header), so pages stay consistent while new events arrive.
- **Audit growth protection**: repeated client errors are deduplicated, request paths are reduced to known routes, and audit writes pause briefly during database outages, so clients cannot control the size of the table and an outage is not amplified.
- **Decoupled operation logging** using Spring application events.
- **Request tracing** with a correlation ID present in the response header and in every log line.
- **Observability** with Spring Boot Actuator (health, info, metrics, and public liveness/readiness probes) and Micrometer timers.

### Data Integrity and Validation

- **Versioned database schema** managed by Flyway migrations and validated by Hibernate at startup.
- **PostgreSQL schema separation**: application objects and Flyway migration history reside in the dedicated `dovaryn_core` schema. The `public` schema is retained for compatibility with historical migrations, while `dovaryn_admin` contains restricted administrative helper functions.
- **Database privilege separation**: separate PostgreSQL roles for application runtime (`dovaryn_api`), Flyway migrations (`dovaryn_migrator`), and isolated tests (`dovaryn_tester`). Runtime access is limited to explicitly granted tables, columns, sequences, and functions; the runtime role does not own application objects or create schemas.
- **Input validation** using Bean Validation, with custom constraints for CPF, account number, check digit, password complexity, password byte length, and reserved usernames.
- **Strict JSON input types**: text fields reject numbers and booleans, and monetary amounts reject strings.
- **Pagination, sorting, and filtering** on list endpoints, with a whitelist of sortable fields per endpoint, a maximum page size of 100, and the `id` as tie-breaker for a stable order.
- **Global exception handling** with a consistent error response.

### Environment and Documentation

- **Environment profiles** (`local`, `prod`, and `test`) that separate database configuration and API documentation exposure.
- **Interactive API documentation** with Swagger UI, enabled only in the `local` profile.

---

## Business Rules

Dovaryn enforces explicit business rules for clients, accounts, financial transactions, user management, and automated savings yield.

For detailed rules, validations, financial constraints, and concurrency behavior, see the [Business Rules Documentation](docs/BUSINESS_RULES.md).

---

## Security

The platform uses stateless JWT authentication, role-based authorization, credential-version token revocation, password validation, login rate limiting, and an audit trail of authentication and access events.

For authentication flows, role permissions, token validation, and security controls, see the [Security Documentation](docs/SECURITY.md).

---

## API Reference

The Dovaryn Banking API provides endpoints for authentication, user and client management, bank accounts, financial transactions, and transaction history.

List endpoints support pagination, sorting, and filtering where applicable. Financial operations require an `Idempotency-Key` header.

For the endpoint catalog, access rules, response behavior, and request examples, see the [API Reference](docs/API.md).

Full request and response schemas are available through Swagger UI when running with the `local` profile.

---

## Operations

Error handling, application logging, correlation IDs, database backup and recovery, migration procedures, Actuator endpoints, and custom metrics are covered in the [Operations Guide](docs/OPERATIONS.md).

---

## Database

Dovaryn uses PostgreSQL for persistence and Flyway for versioned schema migrations.

Application tables, sequences, and functions reside in the dedicated `dovaryn_core` schema. Flyway migration history is also maintained there. Migration V35 moves application objects from the legacy `public` schema into `dovaryn_core`, while `public` remains available for compatibility with historical migrations.

The restricted `dovaryn_admin` schema contains administrative helper functions used during database provisioning and migration.

In the `local` and `prod` profiles, the application runtime and Flyway use separate database roles: `dovaryn_api` for application operations and `dovaryn_migrator` for schema migrations. The `test` profile uses the isolated `dovaryn_tester` role.

The migration process applies explicit least-privilege grants for runtime operations and restricts access to migration metadata and administrative helpers.

For database design, migrations, indexes, integrity constraints, role privileges, and schema details, see the [Database Documentation](docs/DATABASE.md). For database provisioning and environment configuration, see the [Development Guide](docs/DEVELOPMENT.md).

---

## Getting Started

To run Dovaryn locally, you need Java 21 and PostgreSQL 18.

The [Development Guide](docs/DEVELOPMENT.md) explains how to configure environment variables, create the databases, provision PostgreSQL roles, select the Spring profile, start the application, and run the tests.

### Quick Start

1. Clone the repository and enter the project directory:

   ```bash
   git clone https://github.com/lcsalvess/banking-system.git
   cd banking-system
   ```

2. Create the empty `dovaryn_local` and `dovaryn_test` databases.

   For a fresh local installation, provision the PostgreSQL roles and schemas by running [`scripts/db/bootstrap-roles.sql`](scripts/db/bootstrap-roles.sql) against `dovaryn_local` as an authorized PostgreSQL administrator.

   The `local` profile uses `dovaryn_api` for application runtime operations and `dovaryn_migrator` for Flyway migrations. Configure the following environment variables:

   - `DB_LOCAL_URL`
   - `DB_LOCAL_USERNAME`
   - `DB_LOCAL_PASSWORD`
   - `DB_LOCAL_MIGRATOR_USERNAME`
   - `DB_LOCAL_MIGRATOR_PASSWORD`
   - `JWT_SECRET`
   - `AUDIT_PSEUDONYMIZATION_KEY_LOCAL`

   Set `DB_LOCAL_USERNAME` to `dovaryn_api` and `DB_LOCAL_MIGRATOR_USERNAME` to `dovaryn_migrator`.

   `AUDIT_PSEUDONYMIZATION_KEY_LOCAL` is an independent Base64-encoded secret used for audit username pseudonymization. It must contain at least 32 decoded bytes (256 bits) and must not reuse `JWT_SECRET`.

   `JWT_SECRET` must also be Base64-encoded and contain at least 32 decoded bytes (256 bits).

   For running tests, provision the isolated `dovaryn_test` database with `dovaryn_tester` as its owner, as described in the [Development Guide](docs/DEVELOPMENT.md#testing). Also configure:

   - `DB_TEST_URL`
   - `DB_TEST_USERNAME`
   - `DB_TEST_PASSWORD`
   - `JWT_SECRET`
   - `AUDIT_PSEUDONYMIZATION_KEY_TEST`

   Set `DB_TEST_USERNAME` to `dovaryn_tester`. The `test` profile uses the same credentials for the application datasource and Flyway migrations, and excludes the `db/callback` privilege callback.

   `JWT_SECRET` must be Base64-encoded and contain at least 32 decoded bytes (256 bits). Use a dedicated test secret instead of reusing the local or production value.

   `AUDIT_PSEUDONYMIZATION_KEY_TEST` must also be Base64-encoded and contain at least 32 decoded bytes (256 bits). It must be different from the test `JWT_SECRET` and from the local and production audit pseudonymization keys. Do not commit secret values to the repository.

   See the [Development Guide](docs/DEVELOPMENT.md#configuration) for database setup and profile-specific configuration.

   To create the initial administrator, also set `ADMIN_FULL_NAME`, `ADMIN_USERNAME`, `ADMIN_EMAIL`, and `ADMIN_PASSWORD`.

   **Existing databases:** Do not use the fresh-install procedure above for a database that already contains the legacy application schema. Follow the ordered upgrade procedure in the [Operations Guide](docs/OPERATIONS.md#existing-database-upgrade).

3. Start the application using the `local` profile.

   **Windows (PowerShell):**

   ```powershell
   $env:SPRING_PROFILES_ACTIVE = "local"
   .\mvnw.cmd spring-boot:run
   ```

   **Linux / macOS:**

   ```bash
   export SPRING_PROFILES_ACTIVE=local
   ./mvnw spring-boot:run
   ```

The API will be available at `http://localhost:8080`.

### API Documentation

When running with the `local` profile, Swagger UI is available at:

`http://localhost:8080/swagger-ui/index.html`

For endpoint descriptions, request examples, authentication requirements, and pagination details, see the [API Reference](docs/API.md).

### Running Tests

**Windows (PowerShell):**

```powershell
.\mvnw.cmd verify
```

**Linux / macOS:**

```bash
./mvnw verify
```

Tests run against PostgreSQL using the `test` profile. See the [Development Guide](docs/DEVELOPMENT.md#testing) for prerequisites and test coverage.
