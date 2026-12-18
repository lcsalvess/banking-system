# Architecture

The application follows a modular layered architecture, separating responsibilities into distinct components and layers.

## Package Structure

```text
src/main/java/com/lcsalvess/dovaryn
├── bootstrap/          # Application startup and initial administrator creation
├── config/             # Spring configuration and bean declarations
├── context/            # Shared execution context
│   └── correlation/    # Correlation ID context management
├── dto/                # Request and response DTOs, grouped by domain
├── entity/             # Domain entities and enums, grouped by domain
├── event/              # Application events and post-commit event listeners
├── exception/          # Business exceptions, database constraints and error messages
│   └── address/        # Address-related business exceptions
├── external/           # Integrations with external systems
│   └── address/        # External address-provider clients and lookup orchestration
│       ├── brasilapi/
│       ├── config/
│       ├── dto/
│       ├── validation/ # External provider response validation
│       └── viacep/
├── pagination/         # Pagination and sorting components
├── properties/         # Typed application configuration properties
│   ├── audit/
│   └── security/
├── repository/         # Persistence repositories, query specifications and projections
│   ├── audit/          # Append-only audit event writing and read-only audit queries
│   ├── idempotency/    # Transaction idempotency persistence
│   ├── projection/     # Read-only query projections
│   └── specification/  # Dynamic filters
├── serialization/      # Custom JSON serialization
├── service/            # Business rules and application logic
│   ├── account/        # Account operations, row locking and account number generation
│   ├── address/        # Address-resolution application logic
│   ├── audit/          # Audit services, recording, queries and snapshots
│   │   ├── contract/   # Shared audit query contracts
│   │   ├── listener/   # In-transaction audit event listener
│   │   ├── policy/     # Audit policies
│   │   ├── query/      # Audit queries and snapshots
│   │   └── recording/      # Detached audit event recording and supporting components
│   │       ├── deduplication/  # Deduplication keys, reservations and expiration
│   │       ├── event/          # Detached audit event construction and record model
│   │       ├── pseudonymization/ # Audit username pseudonymization
│   │       └── writing/        # Best-effort audit persistence and infrastructure backoff
│   ├── client/         # Client operations
│   ├── security/       # Authentication, JWT, password changes and current user
│   ├── transaction/    # Financial operations
│   │   ├── idempotency/
│   │   ├── query/
│   │   ├── reconciliation/
│   │   └── yield/
│   └── user/           # User operations
├── util/               # Normalization, privacy and time utilities
├── validation/         # Custom Bean Validation constraints and validators
│   ├── account/
│   │   ├── digit/
│   │   └── number/
│   ├── address/        # State validation
│   ├── cpf/
│   ├── daterange/
│   ├── fullname/
│   ├── messages/
│   ├── password/
│   │   ├── bytelength/
│   │   └── strength/
│   └── username/
│       └── reserved/
└── web/                # HTTP entry points and web infrastructure
    ├── audit/              # Audit filters and HTTP audit infrastructure
    │   ├── failure/        # Exception capture and HTTP failure classification
    │   └── request/        # Request attributes, selection and endpoint sanitization
    ├── controller/    # REST endpoints and HTTP request mappers
    │   ├── account/
    │   ├── audit/
    │   │   └── mapper/
    │   ├── authentication/
    │   ├── client/
    │   ├── transaction/
    │   └── user/
    ├── filter/         # General-purpose HTTP filters, including correlation ID propagation
    ├── handler/        # Global HTTP exception handling
    └── security/       # HTTP security infrastructure
        ├── filter/     # JWT authentication filter
        └── handler/    # Authentication entry point (401) and access-denied handler (403)
```

Startup recovery tasks for daily yield processing, transaction idempotency
cleanup, and balance reconciliation use the dedicated
`startupRecoveryExecutor`, keeping them separate from the
`applicationTaskExecutor` used for Spring MVC asynchronous request handling.
The recovery executor has a single worker thread and a queue capacity of two
tasks. These startup recovery tasks run asynchronously after
`ApplicationReadyEvent` and are disabled in the `test` profile.

## Request Flow

The diagram below illustrates the simplified request/response flow, from authentication and authorization through controller and service execution to persistence, external integrations, and response generation.

```mermaid
flowchart TB
    client["Client<br/>HTTP request"]
    security["Filters and Spring Security<br/>Audit trail filter, Correlation ID,<br/>JWT authentication and authorization"]
    controller["REST Controller<br/>Request binding and validation"]
    service["Service Layer<br/>Business rules and transaction management"]

    client --> security --> controller --> service

    service --> repositories["Persistence<br/>Repositories"]
    repositories --> database[("PostgreSQL")]

    service --> integration["Address Integration"]
    integration --> providers["ViaCEP / BrasilAPI"]

    service --> events["Application Events<br/>Audit and logging"]

    service --> result["Business Operation Result<br/>Returned by the Service"]
```

On successful execution, the service returns the operation result to the
controller, which maps it to a response DTO and produces the HTTP response.

### Audit Recording

Audit events follow two paths:

- **In the operation's transaction.** `AuditService#recordSuccess` uses `Propagation.MANDATORY`, so the event commits or rolls back together with the business change. A failure to write it prevents the operation from committing.
- **Outside the transaction.** `AuditTrailRecorder` writes login events and HTTP outcomes through `AuditService#recordDetached` (`REQUIRES_NEW`). It is best-effort and must not be called inside an active transaction. The recorder only orchestrates: `AuditEventFactory` builds the records, `AuditEventDeduplicator` suppresses repeated events within a window, and `AuditEventWriter` performs the write and pauses writes after database availability failures.

`AuditTrailFilter` is registered as a servlet filter with `Ordered.HIGHEST_PRECEDENCE + 10`, outside the Spring Security chain, and records the outcome in a `finally` block, so it sees the final status of 401/403 responses produced by the security handlers and of requests whose chain throws. It only orchestrates: `AuditRequestSelectionPolicy` decides what is recorded, `AuditEndpointPathSanitizer` resolves the stored path, and `AuditFailureReasonMapper` resolves the failure reason. Three details connect it to the rest of the request:

- The `SecurityContext` is already cleared when the filter records, so `JwtAuthenticationFilter` stores the authenticated user in a request attribute (`AuditRequestAttributes`).
- `AuditExceptionCaptureResolver` is registered as the first `HandlerExceptionResolver`. It only stores the exception in a request attribute and returns `null`, so `GlobalExceptionHandler` still builds the response.
- `CorrelationIdFilter` runs inside the security chain, so the audit filter reads the correlation ID from the response header rather than from the MDC.

### Audit Queries

`AuditEventQueryService` is a deliberately non-transactional dispatcher: without an `X-Audit-Snapshot` header it calls `AuditEventQuerySnapshotService#createSnapshot`, and with one it calls `findPage`. Keeping the branch outside the snapshot service lets each method run through its Spring proxy, so its own transaction settings (`REQUIRES_NEW`, `REPEATABLE_READ`) apply; calling one from the other inside the same class would bypass them.

Creating a snapshot reads only the matching event IDs (up to 10,001, to detect an oversized result), discards the oldest active snapshots of the auditor beyond the limit, and stores the metadata and one item per position. Later pages read the stored IDs by position and load the events, which are immutable. The snapshot is bound to the auditor and to hashes of the filters and the sort; the page number and size are free.

The scheduled `SnapshotCleanupJob` delegates expired snapshot cleanup to `SnapshotCleanupService`, which coordinates the execution and metrics publication. `SnapshotCleanupOperation` performs the deletion within a transaction, while PostgreSQL removes dependent snapshot items through the `ON DELETE CASCADE` foreign key. The cleanup schedule is configurable through `core.audit.snapshot.cleanup-cron` and defaults to every 5 minutes. The limits are in `AuditEventQueryPolicy`.

### Error Handling

The following diagram summarizes how authentication, authorization,
request validation, and application errors are converted into HTTP
error responses.

```mermaid
flowchart TB
    security["Filters and Spring Security"]
    controller["REST Controller"]
    service["Service Layer"]

    security --> securityHandlers["RestAuthenticationEntryPoint<br/>RestAccessDeniedHandler<br/>401 Unauthorized / 403 Forbidden"]

    controller --> exceptionHandler["GlobalExceptionHandler"]
    service --> exceptionHandler

    securityHandlers --> response["Structured HTTP error response"]
    exceptionHandler --> response
```
