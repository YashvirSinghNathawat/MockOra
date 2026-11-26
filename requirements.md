# MockOra — Requirements

## 1. Overview

MockOra is an authentication gateway that sits in front of the public TripPin OData V4 service.
It validates incoming credentials, then proxies the request transparently to the upstream service.

```
Client
  │
  │  (Basic Auth or OAuth2 Bearer Token)
  ▼
MockOra (Auth Gateway)
  │  Spring Boot + Spring Authorization Server + Spring Security
  │
  │  (proxies validated request)
  ▼
TripPin OData V4 Service
  https://services.odata.org/TripPinRESTierService/(S(...))/
  │
  ▼
Response returned as-is to client
```

---

## 2. Tech Stack

| Layer | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 3.x |
| Authorization Server | Spring Authorization Server 1.x |
| Resource Server | Spring Security 6.x |
| Proxy | `RestClient` (reverse proxy) |
| Database | SQLite (via `sqlite-jdbc` + Spring Data JPA) |
| Build | Maven |
| Testing | JUnit 5, Spring Boot Test, MockMvc, WireMock |

---

## 3. Development Approach — Test Driven Development (TDD)

Every feature is implemented by writing a failing test first, then writing the minimum production code to make it pass.

### Rules
- No production code without a failing test that justifies it.
- Each test covers one behaviour (Arrange → Act → Assert).
- Tests are the living specification — if behaviour changes, the test changes first.

### Test layers

| Layer | Tool | What it tests |
|---|---|---|
| Unit | JUnit 5 + Mockito | Individual classes in isolation (grant validators, token builders, proxy logic) |
| Integration | Spring Boot Test + MockMvc | Full Spring context — auth flows, security filters, endpoint wiring |
| Proxy | WireMock | Upstream TripPin stubbed locally — verify headers forwarded, auth header stripped |

### TDD cycle per feature
1. Write a failing test describing the expected behaviour.
2. Run (`mvn test`) — confirm it fails for the right reason.
3. Write the minimum production code to pass the test.
4. Run (`mvn test`) — confirm it passes.
5. Refactor if needed, keeping tests green.

---

## 4. Authentication Modes

MockOra must support two authentication mechanisms on every protected route and two OAuth 2.0 grant types.

### 4.1 Basic Authentication

- Client sends `Authorization: Basic <base64(username:password)>` header.
- MockOra validates the credentials against the SQLite `users` table (BCrypt).
- On success, the request is proxied upstream.
- On failure, return `401 Unauthorized`.

### 4.2 OAuth 2.0 — Client Credentials Flow

MockOra acts as both the **Authorization Server** and the **Resource Server**.

#### Authorization Server responsibilities
- Expose a standard token endpoint: `POST /oauth2/token`
- Accept `grant_type=client_credentials` requests.
- Validate `client_id` and `client_secret` from the SQLite `clients` table.
- Issue a signed JWT access token (RS256) with configurable TTL (default: 3600s).
- JWT claims must include `sub` (client_id), `aud` (`mockora`), `iat`, `exp`, `iss`.
- Expose JWKS endpoint: `GET /oauth2/jwks` (for token verification).
- Expose OpenID discovery: `GET /.well-known/openid-configuration`.

#### Resource Server responsibilities
- Intercept all requests to proxied OData routes.
- Validate the `Authorization: Bearer <jwt>` header.
- Verify JWT signature using the local JWKS.
- Verify token expiry, issuer, and audience claims.
- On success, proxy the request upstream.
- On failure, return `401 Unauthorized`.

### 4.3 OAuth 2.0 — Password Grant (Resource Owner Password Credentials)

> **Note:** Password Grant is deprecated in OAuth 2.1 and not supported natively by Spring Authorization Server.
> MockOra implements it as a **custom grant type** for learning purposes.

#### Flow
```
POST /oauth2/token
  grant_type=password
  username=<user>
  password=<password>
  client_id=<client_id>        (optional)
  client_secret=<client_secret> (optional, required if client_id is provided)
```

#### Authorization Server responsibilities
- Register a custom `AuthenticationConverter` and `AuthenticationProvider` for `grant_type=password`.
- If `client_id` and `client_secret` are present:
  - Validate them against the `clients` table.
  - On invalid `client_id` / `client_secret`, return `401 Unauthorized`.
  - On success, include `client_id` claim in the issued JWT.
- If `client_id` and `client_secret` are absent: skip client validation, omit `client_id` claim.
- Validate `username` / `password` against the `users` table (BCrypt).
- On success, issue a signed JWT access token (same RS256 / TTL as Client Credentials).
- JWT claims must include `sub` (username), `aud` (`mockora`), `iat`, `exp`, `iss`, and optionally `client_id`.
- On invalid `username` / `password`, return `400 Bad Request` with `{"error": "invalid_grant"}`.

#### Resource Server responsibilities
- Same JWT validation as Client Credentials — no distinction at the resource server level.

---

## 5. OData V4 Proxy

- All requests matching `/odatav4/trippin/**` are proxied to the TripPin upstream.
- The upstream base URL is configurable via `application.properties`.
- MockOra must preserve:
  - HTTP method (GET, POST, PATCH, DELETE)
  - Query string (`$filter`, `$expand`, `$select`, `$top`, `$skip`, `$orderby`, `$count`, `$format`)
  - Request body (for POST/PATCH)
  - `Content-Type` and `Accept` headers
- MockOra must NOT forward the inbound `Authorization` header to the upstream.
- The upstream session segment `(S(...))` in the TripPin URL is configurable.
- Upstream response (status code, headers, body) is returned to the client unchanged.

---

## 6. Database (SQLite)

Two tables: one for OAuth clients, one for end users (required for Password Grant).

```sql
CREATE TABLE clients (
    client_id     TEXT PRIMARY KEY,
    client_secret TEXT NOT NULL,          -- BCrypt hashed
    description   TEXT,
    enabled       INTEGER DEFAULT 1,      -- 1 = active, 0 = disabled
    created_at    TEXT DEFAULT (datetime('now'))
);

CREATE TABLE users (
    username      TEXT PRIMARY KEY,
    password      TEXT NOT NULL,          -- BCrypt hashed
    description   TEXT,
    enabled       INTEGER DEFAULT 1,      -- 1 = active, 0 = disabled
    created_at    TEXT DEFAULT (datetime('now'))
);
```

- All secrets and passwords are stored BCrypt-hashed.
- No seed data — clients and users are registered via the registration API (see Section 7).

---

## 7. API Surface

| Method | Path | Auth Required | Description |
|---|---|---|---|
| `POST` | `/oauth2/token` | Client credentials only (form body: `client_id` + `client_secret`; Basic Auth header not supported) | Issue JWT — `client_credentials` or `password` grant |
| `GET` | `/oauth2/jwks` | No | Public key set for JWT verification |
| `GET` | `/.well-known/openid-configuration` | No | Discovery document |
| `POST` | `/register/client` | No | Register a new OAuth client (optional `clientName`, optional `description`); server generates and returns `clientId` + `clientSecret` |
| `GET` | `/clients` | No | List all registered clients (excludes `clientSecret`) |
| `DELETE` | `/clients/{clientId}` | No | Delete a registered client |
| `POST` | `/register/user` | No | Register a new user (`username`, `password`, optional `description`) |
| `GET` | `/users` | No | List all registered users (excludes `password`) |
| `DELETE` | `/users/{username}` | No | Delete a registered user |
| `ANY` | `/odatav4/trippin/**` | Yes (Basic or Bearer) | Proxied to TripPin upstream |

---

## 8. Configuration (`application.properties`)

```properties
# Upstream TripPin base URL (session segment included)
mockora.upstream.base-url=https://services.odata.org/TripPinRESTierService/(S(wyifyhsl2wlr2gapwm40vu1h))/

# JWT settings
mockora.jwt.issuer=http://localhost:9090
mockora.jwt.ttl-seconds=3600

# SQLite DB file path
spring.datasource.url=jdbc:sqlite:./mockora.db

# Server port
server.port=9090
```

---

## 9. Non-Functional Requirements

- Runs fully local on a developer machine (no external infrastructure).
- No Docker required.
- Single executable JAR (`mvn package` → `java -jar mockora.jar`).
- Java 21 minimum.
- No UI — API only, testable via `curl` or Postman.

---

## 10. Out of Scope (v1)

- Authorization Code flow, PKCE, Refresh Tokens.
- Multi-tenancy.
- Rate limiting.
- HTTPS/TLS (plain HTTP for local dev).
- Caching upstream responses.

---

## Implementation Steps

| Step | What it delivers | Status |
|------|-----------------|--------|
| 1 | Maven project scaffold + `Client` and `User` JPA entities + `ClientRepository` and `UserRepository` + repository tests | Done |
| 2 | Registration API — `POST /register/client` and `POST /register/user` (open, no auth) with BCrypt hashing | Done |
| 3 | Basic Auth on `/odatav4/trippin/**` — security filter validates credentials against `clients` table | Done |
| 4 | Authorization Server — `POST /oauth2/token` Client Credentials grant + RS256 JWT issuance + JWKS + discovery endpoints | Done |
| 5 | Resource Server — Bearer JWT validation on `/odatav4/trippin/**` (signature, expiry, issuer, audience) | Done |
| 6 | Password Grant — custom `AuthenticationConverter` + `AuthenticationProvider`, optional client validation, mandatory user validation | |
| 7 | OData proxy — `RestClient` forwarding on `/odatav4/trippin/**`, strips `Authorization` header, preserves method/query/body/headers | |
