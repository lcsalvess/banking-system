# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added

- RESTful API for authentication, user management, client management, bank accounts, and financial transactions.
- User management with role assignment, filtering, pagination, deactivation, and reactivation.
- Client registration, lookup, listing, and partial updates, including address information.
- Checking and savings accounts with generated account numbers and check digits.
- Deposit, withdrawal, and account-to-account transfer operations.
- Transaction history, public transaction identifiers, and transfer traceability.
- Financial transaction idempotency using the `Idempotency-Key` header.
- Automatic compounded daily savings yield with recovery of missed processing days.
- Read-only account balance reconciliation.
- Postal code lookup through ViaCEP with BrasilAPI as a fallback provider.
- Append-only audit trail for business operations, authentication events, and relevant HTTP requests.
- Snapshot-based pagination for consistent audit queries.
- Application health monitoring, metrics, and request correlation IDs.
- Interactive API documentation through Swagger UI in the `local` profile.
- Versioned database schema management using Flyway migrations.
- Automated unit and integration tests using PostgreSQL.

### Security

- JWT-based authentication and role-based access control for `ADMIN`, `EMPLOYEE`, and `AUDITOR`.
- BCrypt password hashing and password complexity validation.
- JWT revocation after password changes, user deactivation, role changes, and logout.
- Login rate limiting with temporary blocking and `Retry-After` responses.
- HMAC-SHA-256 pseudonymization of attempted usernames in failed and blocked login audit events.
- Database privilege separation between application runtime and Flyway migration roles.
- Database-level protection of append-only audit records.

[Unreleased]: https://github.com/lcsalvess/banking-system/compare/v1.0.0...HEAD
