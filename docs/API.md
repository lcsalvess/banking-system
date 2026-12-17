# API Reference

## Endpoints

Full request and response schemas are available in Swagger UI
when running with the `local` profile.

| Method | Endpoint                                               | Description                                           | Access        |
| ------ | ------------------------------------------------------ | ------------------------------------------------------| ------------- |
| POST   | `/api/v1/auth/login`                                   | Authenticate and receive a JWT                        | Public        |
| POST   | `/api/v1/auth/logout`                                  | Log out and invalidate all previously issued tokens   | Authenticated |
| PATCH  | `/api/v1/auth/password`                                | Change the password of the authenticated user         | Authenticated |
| GET    | `/api/v1/users/me`                                     | Retrieve the authenticated user's profile             | Authenticated |
| POST   | `/api/v1/users`                                        | Create a user                                         | `ADMIN`       |
| GET    | `/api/v1/users`                                        | Retrieve a paginated list of users                    | `ADMIN`       |
| PATCH  | `/api/v1/users/{employeeId}/deactivate`                | Deactivate a user account                             | `ADMIN`       |
| PATCH  | `/api/v1/users/{employeeId}/reactivate`                | Reactivate a user account                             | `ADMIN`       |
| PATCH  | `/api/v1/users/{employeeId}/role`                      | Change the role of a user                             | `ADMIN`       |
| POST   | `/api/v1/clients`                                      | Register a client                                     | `EMPLOYEE`    |
| GET    | `/api/v1/clients`                                      | Retrieve a paginated list of clients                  | `EMPLOYEE`    |
| GET    | `/api/v1/clients/{clientId}`                           | Get a client by ID                                    | `EMPLOYEE`    |
| PATCH  | `/api/v1/clients/{clientId}`                           | Partially update a client                             | `EMPLOYEE`    |
| GET    | `/api/v1/clients/{clientId}/accounts`                  | List the accounts of a client (paginated)             | `EMPLOYEE`    |
| POST   | `/api/v1/accounts`                                     | Create a checking or savings account                  | `EMPLOYEE`    |
| GET    | `/api/v1/accounts`                                     | Retrieve a paginated list of accounts                 | `EMPLOYEE`    |
| GET    | `/api/v1/accounts/{accountNumber}?digit=`              | Get an account                                        | `EMPLOYEE`    |
| PATCH  | `/api/v1/accounts/{accountNumber}?digit=`              | Cancel an account                                     | `EMPLOYEE`    |
| POST   | `/api/v1/transactions/deposits`                        | Deposit                                               | `EMPLOYEE`    |
| POST   | `/api/v1/transactions/withdrawals`                     | Withdraw                                              | `EMPLOYEE`    |
| POST   | `/api/v1/transactions/transfers`                       | Transfer between accounts                             | `EMPLOYEE`    |
| GET    | `/api/v1/accounts/{accountNumber}/transactions?digit=` | Transaction history of an account                     | `EMPLOYEE`    |
| GET    | `/api/v1/transactions/{transactionCode}`               | Get a transaction by its public UUID                  | `EMPLOYEE`    |
| GET    | `/api/v1/audit-events`                                 | Search the audit trail using filters and pagination   | `AUDITOR`     |

`accountNumber` must have between 5 and 20 digits and `digit` exactly 1 digit, both in the path/query parameters and in request bodies.

The deposit, withdrawal, and transfer endpoints require an `Idempotency-Key` header with a UUID. Repeating a request with the same key and payload returns the original result; reusing the key with a different operation or payload returns `409 Conflict`.

An administrator can deactivate other users but cannot deactivate
their own account. Such a request returns `403 Forbidden`.
The last active administrator also cannot be deactivated.

`PATCH /api/v1/users/{employeeId}/role` receives `{"role": "ADMIN|EMPLOYEE|AUDITOR"}`. An administrator cannot change their own role (`403 Forbidden`), and the role of the technical `system_migration` user cannot be changed (`409 Conflict`). Requesting the role the user already has returns the user unchanged. A successful change revokes every token issued to that user, so they must authenticate again.

`POST /api/v1/auth/login` returns `401 Unauthorized` with a generic message for invalid credentials, a disabled account, or an unknown username, so the response does not reveal whether the account exists. Every login outcome is recorded in the audit trail (see [Audit Trail](BUSINESS_RULES.md#audit-trail)).

`POST /api/v1/auth/login` is rate limited per client IP, per username and IP, and per username (see [Login Rate Limiting](SECURITY.md#login-rate-limiting)). When a limit is reached, it returns `429 Too Many Requests` with a `Retry-After` header holding the number of seconds to wait:

```http
HTTP/1.1 429 Too Many Requests
Retry-After: 900
```

`POST /api/v1/auth/logout` invalidates every token issued to the authenticated user by incrementing their `token_version`. This includes tokens issued to other sessions and devices. The endpoint requires authentication and returns `204 No Content` on success. The previously issued tokens are rejected with `401 Unauthorized`, and the user must log in again.

Yield is not exposed as an endpoint: it is credited automatically (see [Savings Yield](BUSINESS_RULES.md#savings-yield)) and shows up in the transaction history as `YIELD` transactions.

Request bodies are strict about JSON types: text fields reject numbers and booleans (`"accountNumber": 99999` is rejected), and monetary amounts reject strings (`"amount": "100.00"` is rejected; send `100.00`). Both return `400 Bad Request`.

## Pagination, Sorting, and Filtering

List endpoints accept `page`, `size`, and `sort` (for example `sort=balance,desc`). The maximum page size is 100, and larger values are capped. Sorting by a property outside the list of an endpoint returns `400 Bad Request`.

To guarantee deterministic pagination, each endpoint uses a stable unique tie-breaker whenever it is not already part of the effective sort. The tie-breaker may differ between endpoints, as described in the table below.

| Endpoint                                                   | Filters                                                                                                  | Sortable fields                                                                                                                   | Default sort                                 | Default size |
| ---------------------------------------------------------- | -------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------- | ------------ |
| `GET /api/v1/users`                                        | `search`, `role`, `active`                                                                               | `employeeId`, `fullName`, `username`, `email`, `role`, `active`                                                                   | `employeeId` ascending                       | 20           |
| `GET /api/v1/clients`                                      | `name`                                                                                                   | `id`, `name`                                                                                                                      | `id` ascending                               | 10           |
| `GET /api/v1/accounts`                                     | -                                                                                                        | `accountNumber`, `balance`, `status`, `type`                                                                                      | `accountNumber` ascending                    | 10           |
| `GET /api/v1/clients/{clientId}/accounts`                  | `type`, `status`                                                                                         | `accountNumber`, `balance`, `status`, `type`                                                                                      | `accountNumber` ascending                    | 10           |
| `GET /api/v1/accounts/{accountNumber}/transactions?digit=` | `type`, `startDate`, `endDate`                                                                           | `createdAt`, `id`, `type`, `amount`                                                                                               | `createdAt` descending, then `id` descending | 10           |
| `GET /api/v1/audit-events`                                 | `startDate`, `endDate`, `eventType`, `outcome`, `actorUserId`, `actorUsername`, `entityType`, `entityId` | `id`, `eventType`, `outcome`, `actorType`, `actorUserId`, `actorUsername`, `entityType`, `entityId`, `correlationId`, `createdAt` | `createdAt` descending, then `id` descending | 20           |

When creating a HUMAN user, `fullName` is required and
must not be blank. The `employeeId` is generated automatically
and must not be supplied by the client.

For the users endpoint, `employeeId` is used as the pagination tie-breaker because it is unique among human users. The internal `id` is not exposed as a sortable field or used as the tie-breaker.

On the transaction history, `startDate` and `endDate` use the `yyyy-MM-dd` format and are inclusive. Dates are interpreted in the `America/Sao_Paulo` timezone: `startDate` includes transactions from the beginning of that local calendar day, and `endDate` includes the entire day, implemented using an exclusive upper bound at the beginning of the following day. Both dates must be between `2020-01-01` and the current date in the application timezone, and `startDate` cannot be after `endDate` (`400 Bad Request`).

On the accounts of a client, `type` accepts `CHECKING` or `SAVINGS` and `status` accepts `ACTIVE` or `CANCELLED`. Cancelled accounts are included unless the `status` filter excludes them. A client that does not exist returns `404 Not Found`, and an invalid filter value or sort property returns `400 Bad Request`.

### Audit Event Queries

`GET /api/v1/audit-events` is restricted to users with the `AUDITOR`
role. It returns a paginated, read-only view of the audit trail.

The endpoint supports the following optional filters:

- `startDate` and `endDate`: inclusive dates in `yyyy-MM-dd` format, interpreted in the `America/Sao_Paulo` timezone. The start date includes the beginning of that local calendar day; the end date includes the entire day, using an exclusive upper bound at the beginning of the following local calendar day. Dates must be between `2020-01-01` and the current date in the application timezone, and the start date cannot be after the end date. When both dates are provided, the inclusive range cannot exceed 366 calendar days. The 366-day limit does not apply when only one date is provided.
- `eventType`: exact event type.
- `outcome`: recorded outcome (`SUCCESS`, `FAILURE`, or `DENIED`).
- `actorUserId`: positive numeric ID of the actor.
- `actorUsername`: case-insensitive search by the beginning of the username.
- `entityType`: exact type of the affected entity.
- `entityId`: exact affected entity ID.

Each event contains `id`, `eventType`, `outcome`, `actorType`, `actorUserId`, `actorUsername`, `entityType`, `entityId`, `correlationId`, and `createdAt`. Security and HTTP events also contain `ipAddress`, `reason`, and `httpStatus`. Fields without a value are omitted from the response.

The event types currently generated are the business events (`USER_CREATED`, `USER_DEACTIVATED`, `USER_REACTIVATED`, `USER_PASSWORD_CHANGED`, `USER_ROLE_CHANGED`, `CLIENT_CREATED`, `CLIENT_UPDATED`, `ACCOUNT_CREATED`, `ACCOUNT_CANCELLED`, `DEPOSIT`, `WITHDRAWAL`, and `TRANSFER`), the system-generated yield events (`YIELD` and `YIELD_RUN`), and the security and HTTP events (`LOGIN_SUCCESS`, `LOGIN_FAILURE`, `LOGIN_BLOCKED`, and `HTTP_REQUEST_COMPLETED`). A request normally produces a business or login event and an `HTTP_REQUEST_COMPLETED` event with the same `correlationId`.

The `USER_FULL_NAME_POPULATED` event may still appear in historical audit records. It is retained for backward compatibility but is no longer generated by the application.

Blank optional text filters are ignored. Invalid filters, dates,
pagination, or sorting parameters return `400 Bad Request`.

The default page size is 20, and the maximum is 100. The response
contains the event records in `content` and pagination metadata in
`page`. Sorting uses `id` as a deterministic tie-breaker when it is
not already included in the requested sort.

#### Stable pagination with snapshots

Audit events are appended continuously, so paging through a live query could
repeat or skip events. To avoid it, a request without the `X-Audit-Snapshot`
header materializes the matching event IDs and their order as a snapshot and
returns its identifier in the `X-Audit-Snapshot` response header. Send that
header, with the same filters and sort, to read other pages of the same result:

- The page number and the page size can change between requests; the filters
  and the sort cannot. A different filter or sort, an unknown, expired, or
  malformed identifier, or a snapshot created by another auditor returns
  `400 Bad Request` with the same message in every case.
- A snapshot expires 15 minutes after its creation. Events recorded after the
  snapshot was created are not part of it; send the request again without the
  header to take a new snapshot.
- A query that matches more than 10,000 events returns `400 Bad Request`.
  Narrow the filters or the date range.
- Each auditor keeps at most 5 active snapshots. Creating another one discards
  the oldest, whose identifier then returns `400 Bad Request`.
- A page beyond the last one is valid and returns an empty `content`.

### Transaction History Snapshots

The account transaction history endpoint
(`GET /api/v1/accounts/{accountNumber}/transactions`) supports stable
pagination through the `X-Transaction-Snapshot` header.

- **First request.** Send the request without the
  `X-Transaction-Snapshot` header. The response includes this header with
  a snapshot identifier that establishes the upper transaction ID boundary
  for subsequent pages.
- **Subsequent requests.** Send the same `X-Transaction-Snapshot` value
  when requesting other pages of the same transaction history. This keeps
  transactions created after the initial request out of subsequent pages.
- **New snapshot.** To establish a new transaction history boundary,
  send a request without the `X-Transaction-Snapshot` header.
- **Invalid snapshot.** An invalid snapshot identifier returns
  `400 Bad Request`.

## Address Lookup Integration

Address lookup is not exposed as a standalone endpoint. It is performed internally by `POST /api/v1/clients` and by `PATCH /api/v1/clients/{clientId}` when address data is included. The client operations can return `404 Not Found` when the postal code is not found or `503 Service Unavailable` when the address providers cannot resolve it due to failures.

## Actuator Endpoints

| Method | Endpoint                     | Description                          | Access               |
| ------ | ---------------------------- | ------------------------------------ | -------------------- |
| GET    | `/actuator/health/liveness`  | Liveness probe (no details)          | Public               |
| GET    | `/actuator/health/readiness` | Readiness probe (no details)         | Public               |
| GET    | `/actuator/health`           | Application health                   | `EMPLOYEE`, `ADMIN`  |
| GET    | `/actuator/info`             | Application information              | `EMPLOYEE`, `ADMIN`  |
| GET    | `/actuator/metrics`          | Micrometer metrics                   | `ADMIN`              |

---

## Examples

The following examples illustrate the main API workflows. Replace the placeholder tokens and identifiers with values returned by your own requests.

```bash
# 1. Log in as the initial admin (replace with the configured ADMIN_PASSWORD)
curl -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username": "admin", "password": "SecurePass123!"}'

# 2. Create an employee (ADMIN only; use a password that meets the password policy)
curl -X POST http://localhost:8080/api/v1/users \
  -H "Authorization: Bearer <admin-token>" \
  -H "Content-Type: application/json" \
  -d '{"fullName": "Employee Name", "username": "employee", "email": "employee@example.com", "password": "SecurePass123!", "role": "EMPLOYEE"}'

# 3. Log in as the employee, who operates clients, accounts, and transactions
curl -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username": "employee", "password": "SecurePass123!"}'

# 4. Deposit into an account (each financial request requires an idempotency key)
curl -X POST http://localhost:8080/api/v1/transactions/deposits \
  -H "Authorization: Bearer <employee-token>" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: 8e26c4a1-2f5d-4b8a-9c31-7d6e5f4a3210" \
  -d '{"accountNumber": "00001", "digit": "<account-digit>", "amount": 150.00}'

# 5. Partially update a client (only the fields sent are changed)
curl -X PATCH http://localhost:8080/api/v1/clients/1 \
  -H "Authorization: Bearer <employee-token>" \
  -H "Content-Type: application/json" \
  -d '{"phoneNumber": "11987654321", "address": {"postalCode": "01001000", "streetNumber": "100"}}'

# 6. Look up a transaction by its public code
curl 'http://localhost:8080/api/v1/transactions/<transaction-code>' \
  -H "Authorization: Bearer <employee-token>"

# 7. Change your own password (all previously issued tokens become invalid)
curl -X PATCH http://localhost:8080/api/v1/auth/password \
  -H "Authorization: Bearer <employee-token>" \
  -H "Content-Type: application/json" \
  -d '{"currentPassword": "SecurePass123!", "newPassword": "EvenMoreSecure456!"}'

# 8. Log out (log in again after the password change)
# Use a newly issued token from a fresh login.
curl -X POST http://localhost:8080/api/v1/auth/logout \
  -H "Authorization: Bearer <fresh-employee-token>"

# 9. Deactivate a user (ADMIN only)
curl -X PATCH 'http://localhost:8080/api/v1/users/<employee-id>/deactivate' \
  -H "Authorization: Bearer <admin-token>"

# 10. Change a user's role (ADMIN only, never your own)
curl -X PATCH 'http://localhost:8080/api/v1/users/<employee-id>/role' \
  -H "Authorization: Bearer <admin-token>" \
  -H "Content-Type: application/json" \
  -d '{"role": "AUDITOR"}'

# 11. Search audit events (AUDITOR only)
curl 'http://localhost:8080/api/v1/audit-events?startDate=2026-10-01&endDate=2026-10-26&eventType=TRANSFER&outcome=SUCCESS&page=0&size=20&sort=createdAt,desc' \
-H "Authorization: Bearer <auditor-token>"

# 12. List the active savings accounts of a client
curl 'http://localhost:8080/api/v1/clients/1/accounts?type=SAVINGS&status=ACTIVE' \
  -H "Authorization: Bearer <employee-token>"
```

Transactions are returned with their public identifier, and the internal database ID is not exposed:

Timestamp fields such as `createdAt` represent instants and are returned in ISO 8601 format in UTC, using the `Z` suffix. Clients should convert these instants to the appropriate timezone for display.

```json
{
  "transactionCode": "3f6c1d52-8a0e-4b7d-9c41-2e5a7b9d0f13",
  "type": "DEPOSIT",
  "amount": 150.00,
  "createdAt": "2026-09-30T14:32:10Z",
  "balanceAfter": 150.00
}
```

The `type` field can be `DEPOSIT`, `WITHDRAWAL`, `TRANSFER_SENT`, `TRANSFER_RECEIVED`, or `YIELD`.

Transfer transactions also include the `transferCode` shared by both legs of the transfer. The field is omitted for other transaction types:

```json
{
  "transactionCode": "7b0e4a91-5c2d-4f38-8d16-a3c9e1f20b64",
  "transferCode": "c4d8f2a6-19b3-4e57-a0d2-6f81b5e3c790",
  "type": "TRANSFER_SENT",
  "amount": 100.00,
  "createdAt": "2026-10-09T14:20:45Z",
  "balanceAfter": 100.00
}
```
