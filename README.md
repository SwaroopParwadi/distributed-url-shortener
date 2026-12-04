# Distributed URL Shortener

A deployed full-stack URL shortening and analytics platform built as an internship portfolio project. The system creates compact Base62 links, supports custom aliases, redirects through a Redis-backed read path, records click analytics, and provides passwordless email OTP authentication.

The repository uses a Spring Boot API, PostgreSQL, Redis, a reusable Node.js OTP service, MongoDB, and a lightweight browser frontend. Its components can run together on a local machine or be deployed as independently configurable services.

> **Project status: deployed and operational.**
>
> The browser frontend is hosted on Vercel. The Spring Boot API and the private OTP process run together in a Docker container on Render. PostgreSQL is hosted by Neon, Redis by Upstash, OTP data by MongoDB Atlas, and transactional email is delivered through Brevo.

[![Project CI](https://github.com/SwaroopParwadi/distributed-url-shortener/actions/workflows/ci.yml/badge.svg)](https://github.com/SwaroopParwadi/distributed-url-shortener/actions/workflows/ci.yml)

## Live deployment

| Resource | Address |
| --- | --- |
| Frontend | Deployed on Vercel. Add the production URL shown in the Vercel project dashboard here. |
| Backend health | [https://distributed-url-shortener-sn5y.onrender.com/api/health](https://distributed-url-shortener-sn5y.onrender.com/api/health) |
| Backend origin and public short-link host | `https://distributed-url-shortener-sn5y.onrender.com` |
| Source repository | [github.com/SwaroopParwadi/distributed-url-shortener](https://github.com/SwaroopParwadi/distributed-url-shortener) |

The free Render service may sleep after inactivity. Its first request can show a wake-up page while the Java process, OTP process, and external connections initialize. Refresh the health endpoint after the service becomes ready.

## Contents

- [Live deployment](#live-deployment)
- [What the project does](#what-the-project-does)
- [Main capabilities](#main-capabilities)
- [Architecture](#architecture)
- [Why these technologies were selected](#why-these-technologies-were-selected)
- [How the major workflows operate](#how-the-major-workflows-operate)
- [Repository structure](#repository-structure)
- [Backend package and file guide](#backend-package-and-file-guide)
- [Frontend file guide](#frontend-file-guide)
- [OTP service file guide](#otp-service-file-guide)
- [Infrastructure and evidence file guide](#infrastructure-and-evidence-file-guide)
- [Database design](#database-design)
- [API reference](#api-reference)
- [Configuration reference](#configuration-reference)
- [Local setup](#local-setup)
- [Running the application](#running-the-application)
- [Testing](#testing)
- [Continuous integration](#continuous-integration)
- [Redirect benchmark](#redirect-benchmark)
- [Production deployment](#production-deployment)
- [Completed production hardening](#completed-production-hardening)
- [Security design](#security-design)
- [Known limitations](#known-limitations)
- [Repository cleanup](#repository-cleanup)
- [Future improvements](#future-improvements)
- [Troubleshooting](#troubleshooting)

## What the project does

The application converts a long HTTP or HTTPS URL into a short URL such as the following.

```text
https://very-long-example.com/articles/architecture?id=42
                         ↓
https://short.example/4C92
```

Opening the short URL produces an HTTP `302 Found` response whose `Location` header contains the original destination. The redirect lookup first checks Redis. A cache miss falls back to PostgreSQL, and a Redis outage also falls back to PostgreSQL. This keeps redirects available when the optional cache cannot be reached.

Guests can create generated links or request available custom aliases, add titles, and set expiration times. Signed-in users receive the same creation features with ownership attached, allowing them to list, edit, disable, delete, and analyze their links later.

Authentication is passwordless. A separate OTP service emails a six-digit code, verifies it, and returns a short-lived signed verification token. The Spring Boot backend validates and consumes that token once before creating an account or issuing an application access token.

## Main capabilities

- Generated Base62 short codes backed by a PostgreSQL sequence
- Optional custom aliases containing letters, numbers, hyphens, and underscores
- Guest link creation and authenticated link ownership
- Passwordless signup and signin through email OTPs
- One-time consumption of OTP verification tokens
- Stateless application JWT access tokens
- Redis redirect cache with PostgreSQL fallback
- Cache stampede reduction through a short Redis lease
- Link expiration, disabling, editing, listing, and deletion
- Asynchronous click-event recording
- Daily analytics for selectable periods from 1 to 90 days
- Flyway-managed database migrations
- Health endpoints for deployment checks
- Redis-backed IP rate limiting for public OTP requests and link creation
- JWT issuer, audience, type, expiry, signature, subject, and active-account validation
- Scheduled deletion of expired consumed verification-token records
- Graceful Spring Boot, OTP, and analytics-writer shutdown
- Micrometer counters and queue-depth gauge for asynchronous click persistence
- Local redirect load-testing script and committed benchmark evidence
- GitHub Actions checks for repository safety, Java tests, OTP tests, and frontend syntax
- Multi-stage Docker image for the combined Render deployment
- Responsive frontend with no browser framework dependency

## Architecture

```mermaid
flowchart TD
    Browser[Browser frontend]
    API[Spring Boot API]
    OTP[Node.js OTP service]
    Postgres[(PostgreSQL)]
    Redis[(Redis)]
    Mongo[(MongoDB)]
    SMTP[SMTP provider]

    Browser -->|API requests| API
    Browser -->|Short URL| API
    API -->|Users, links, clicks, token use| Postgres
    API -->|Redirect cache| Redis
    API -->|Request and verify OTP| OTP
    OTP -->|OTP records and request limits| Mongo
    OTP -->|Verification email| SMTP
```

### Component responsibilities

| Component | Responsibility | Persistent state |
| --- | --- | --- |
| Frontend | User interface, same-origin API calls, temporary browser session state | `sessionStorage` in the current browser tab |
| Spring Boot backend | Link creation, redirect resolution, user accounts, authorization, link management, and analytics | PostgreSQL |
| Redis | Low-latency redirect lookups and short cache leases | Cached data with a configured TTL |
| OTP service | OTP generation, delivery, verification, throttling, and verification-token issuance | MongoDB in production |
| SMTP provider | Delivery of OTP emails | Provider-managed |
| PostgreSQL | Source of truth for users, links, click events, and consumed verification tokens | Durable relational storage |
| MongoDB | Durable OTP records and hourly OTP request history | Durable document storage |

### Deployed component map

| Logical component | Production provider | Network exposure |
| --- | --- | --- |
| Static frontend | Vercel | Public HTTPS |
| Spring Boot backend | Render Docker web service | Public HTTPS on Render's assigned `PORT` |
| Node.js OTP service | Same Render container | Loopback only at `127.0.0.1:4000` |
| PostgreSQL | Neon | TLS connection from the backend |
| Redis | Upstash | TLS connection from the backend |
| MongoDB | MongoDB Atlas | TLS connection from the OTP process |
| SMTP relay | Brevo | Outbound SMTP through port `2525` |

The OTP service is a separate process and reusable module even though the no-cost deployment co-locates it with Spring Boot. It is deliberately bound to loopback and is not directly exposed to the internet. Public OTP requests pass through the Spring API, where request validation and IP throttling are applied before the backend contacts the OTP process.

### What “distributed” means here

The project is distributed at the service and data-layer boundaries: the browser frontend, Spring API, OTP process, PostgreSQL, Redis, MongoDB, and SMTP relay communicate over explicit network interfaces and own different responsibilities. Stateless application JWTs and shared cloud data stores allow additional backend instances to participate without storing user sessions in one process.

The public portfolio deployment intentionally uses one Render compute instance for cost control; it is not presented as a multi-region or infinitely scalable production system. Scaling it further would require multiple backend replicas, load balancing, coordinated deployment, provider connection-limit planning, durable analytics delivery, centralized observability, and failure testing. This distinction keeps the architecture discussion realistic and separates implemented behavior from future scale claims.

## Why these technologies were selected

### Java 21 and Spring Boot

Java and Spring Boot implement the main backend because the project benefits from strong typing, mature transaction handling, dependency injection, validation, security filters, database abstractions, and operational health endpoints. These features fit a service that coordinates authentication, link ownership, cache invalidation, database migrations, and concurrent updates.

The backend remains stateless between HTTP requests. Durable state lives in PostgreSQL and shared cache state lives in Redis, which makes horizontal scaling possible after deployment-specific testing.

### Where React fits

React is a browser user-interface library. The Java service owns server responsibilities such as authentication, persistence, redirects, authorization, and transactional consistency. A React application could replace the current frontend without replacing the Spring Boot backend.

The current interface uses HTML, CSS, and vanilla JavaScript because the UI has a small number of screens and no complex client-side routing. This choice keeps the bundle small, removes a build pipeline, and demonstrates direct knowledge of browser APIs. React would become valuable if the product gained many screens, shared interactive components, richer state management, or a larger frontend team.

### Spring Boot compared with other backend choices

| Option | Fit for this project |
| --- | --- |
| Java and Spring Boot | Strong fit for transactional workflows, security configuration, PostgreSQL integration, validation, and a structured multi-layer backend |
| Node.js and Express | Excellent for small services and asynchronous I/O. It is used for the reusable OTP service and its email ecosystem |
| Python and FastAPI | Productive for API development and data-heavy features. The current project gains more from Spring Security and the Java persistence stack |
| Go | Efficient and compact for high-throughput services. It would require more application-level assembly for the current security and persistence features |

### PostgreSQL

PostgreSQL is the source of truth because link ownership, unique aliases, user relationships, click events, and one-time token consumption need constraints and transactions. A database sequence allocates IDs safely across concurrent backend instances.

### Redis

Redirects are read-heavy and latency-sensitive. Redis stores resolved destinations for a short period, reducing repeated PostgreSQL reads. The application catches cache connection failures and continues through PostgreSQL, so cache availability does not determine redirect correctness.

### MongoDB for OTP state

OTP records are short-lived documents with TTL indexes, request histories, and frequent replacement. MongoDB supports that access pattern and automatically removes expired records through TTL indexes. Development can use memory storage, while production requires MongoDB to preserve OTP state across restarts and multiple instances.

### Node.js for the OTP service

The OTP component is designed as a reusable module. Node.js provides a concise Express router, mature SMTP support through Nodemailer, MongoDB drivers, and straightforward integration into other JavaScript services.

### Vanilla frontend

The frontend has no runtime package dependencies. A small Node server serves the three static assets and proxies `/api/*` requests to the backend during local development. The same assets can be deployed as a static site with an external rewrite for API requests.

## How the major workflows operate

### Generated short-link creation

1. The frontend submits the original URL and optional metadata to `POST /api/v1/links`.
2. Bean Validation enforces request size and expiration constraints.
3. `UrlValidationService` accepts only HTTP and HTTPS destinations, rejects credentials and control characters, validates aliases, and normalizes titles.
4. PostgreSQL allocates the next value from `short_links_id_seq`.
5. `Base62Encoder` converts the numeric ID into a compact code.
6. A native insert uses `ON CONFLICT DO NOTHING` to handle an alias collision without aborting the transaction.
7. The API returns the stored link and its public short URL.

Migration `V2__configure_link_sequence.sql` advances the link sequence to at least `1,000,000`. The first generated value therefore encodes to a compact multi-character code such as `4C92` instead of exposing very small sequential values.

### Custom alias creation

1. The requested alias must contain 4 to 32 allowed characters.
2. Reserved application paths are rejected case-insensitively.
3. PostgreSQL allocates an internal numeric ID.
4. The insert succeeds when the alias is free.
5. A duplicate alias returns `409 Conflict`.

### Redirect resolution

```mermaid
flowchart TD
    Request[GET short code] --> Cache{Redis hit}
    Cache -->|Yes| Redirect[302 redirect]
    Cache -->|No or unavailable| Database[Read PostgreSQL]
    Database --> State{Active and unexpired}
    State -->|Yes| Fill[Fill cache when lease is owned]
    Fill --> Redirect
    State -->|Unknown| Missing[404 Not Found]
    State -->|Disabled or expired| Gone[410 Gone]
```

The cache lookup uses a five-second lease value. The first reader that finds an empty key stores the lease. Other concurrent readers avoid overwriting that reader's cache fill. The backend remains correct when Redis is unavailable because it catches cache access errors and reads PostgreSQL.

Successful `GET` redirects enqueue a click event. `HEAD` requests resolve the destination without recording a click.

### Signup and signin

1. The browser requests an OTP through the Spring backend.
2. The backend forwards the request to the OTP service.
3. The OTP service normalizes the email, applies cooldown and hourly request limits, generates a cryptographically random six-digit code, stores an HMAC hash, and sends the code by email.
4. The browser submits the code through the backend.
5. The OTP service verifies the code and returns a short-lived JWT containing the verified email, purpose, scope, issuer, expiration, and unique token ID.
6. The browser submits the verification token to the signup or signin completion endpoint.
7. The Spring backend independently verifies the signature, issuer, purpose, scope, expiration, email, and token ID.
8. A SHA-256 hash of the token ID is inserted into `consumed_verification_tokens`.
9. The unique primary key prevents the same verification token from being used twice.
10. The backend creates or loads the user and returns a separate application JWT.

The OTP JWT secret and application JWT secret must have different values. Each secret must contain at least 32 bytes.

### Link management

Only the owner can list, fetch, modify, or delete an owned link. Updates lock the selected row with a pessimistic write lock. Cache eviction runs after a successful transaction commit so a rolled-back database change does not invalidate a correct cache entry.

### Analytics

Redirects enqueue click inserts on a bounded single-thread executor. The analytics endpoint queries `click_events` in UTC, fills dates with zero clicks, and returns a daily series and total for the requested period.

The current click writer uses a configurable bounded queue with a default capacity of 4,096. It exposes Micrometer counters for persisted, failed, and dropped events plus a queue-depth gauge. When the queue is full, new analytics events are rejected and counted without delaying redirect responses. During graceful shutdown, the writer stops accepting work and waits up to the configured timeout for queued events to finish before counting abandoned tasks as dropped. Analytics therefore remain intentionally best-effort under extreme overload, while loss is observable instead of silent.

## Repository structure

Generated folders shown in a local editor are included below for explanation. They should stay out of Git.

```text
Distributed URL Shortener/
├── .github/
│   └── workflows/
│       └── ci.yml
├── backend/
│   ├── .mvn/wrapper/
│   │   └── maven-wrapper.properties
│   ├── mvnw
│   ├── mvnw.cmd
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/com/urlshortener/
│   │   │   │   ├── analytics/
│   │   │   │   ├── config/
│   │   │   │   ├── controller/
│   │   │   │   ├── dto/
│   │   │   │   ├── entity/
│   │   │   │   ├── exception/
│   │   │   │   ├── redirect/
│   │   │   │   ├── repository/
│   │   │   │   ├── security/
│   │   │   │   ├── service/
│   │   │   │   ├── util/
│   │   │   │   └── UrlShortenerApplication.java
│   │   │   └── resources/
│   │   │       ├── db/migration/
│   │   │       │   ├── V1__create_tables.sql
│   │   │       │   └── V2__configure_link_sequence.sql
│   │   │       └── application.yml
│   │   └── test/java/com/urlshortener/
│   │       ├── redirect/
│   │       ├── security/
│   │       ├── service/
│   │       └── util/
│   ├── target/                         # Generated by Maven, never commit
│   └── pom.xml
├── frontend/
│   ├── public/
│   │   ├── index.html
│   │   ├── styles.css
│   │   └── app.js
│   ├── package-lock.json
│   ├── package.json
│   ├── vercel.json
│   └── server.mjs
├── results/
│   ├── postgres-only.json
│   ├── redis-warm.json
│   └── redis-outage.json
├── scripts/
│   └── load-tests/
│       └── redirect_benchmark.py
├── universal-email-otp/
│   ├── example/
│   │   └── server.js
│   ├── src/
│   │   ├── config.js
│   │   ├── email.js
│   │   ├── index.js
│   │   └── store.js
│   ├── node_modules/                   # Generated by npm, never commit
│   ├── .env                            # Local secrets, never commit
│   ├── .env.example
│   ├── .gitignore
│   ├── LICENSE
│   ├── package-lock.json
│   ├── package.json
│   ├── README.md
│   ├── server.js
│   └── test/
│       └── otp.test.js
├── deploy/
│   └── start.sh
├── .dockerignore
├── .env                                # Local backend secrets, never commit
├── .env.example
├── .gitignore
├── Dockerfile
└── docker-compose.yml
```

## Backend package and file guide

### Backend root and resources

| Path | Purpose | Importance |
| --- | --- | --- |
| `backend/pom.xml` | Maven project definition, Java version, dependencies, test framework, and Spring Boot packaging plugin | Required to build and run the backend |
| `backend/mvnw` and `backend/mvnw.cmd` | Maven Wrapper launchers for Linux/macOS and Windows | Allow contributors and CI to use the configured Maven distribution without installing Maven globally |
| `backend/.mvn/wrapper/` | Maven Wrapper configuration | Must remain committed with the wrapper scripts |
| `application.yml` | Server, datasource, JPA, Flyway, actuator, JWT, OTP client, logging, and cache configuration | Required at runtime |
| `V1__create_tables.sql` | Creates users, short links, click events, daily statistics, consumed-token storage, constraints, and indexes | Required for a new database |
| `V2__configure_link_sequence.sql` | Advances the existing link sequence without losing allocated values | Required for the current Base62 code range |
| `UrlShortenerApplication.java` | Spring Boot entry point and component-scan root | Required to start the backend |
| `target/` | Compiled classes, copied resources, test classes, Surefire reports, and packaged JAR output | Generated and safe to delete because Maven recreates it |

#### Why Maven creates `backend/target/`

`target/` is Maven's standard build-output directory. It appears after commands such as `./mvnw test`, `./mvnw package`, or `./mvnw spring-boot:run`. It is not another copy of the source project and it should never be edited manually.

Typical contents include:

| Generated path | Purpose |
| --- | --- |
| `target/classes/` | Compiled production `.class` files plus copied resources such as `application.yml` and Flyway SQL |
| `target/test-classes/` | Compiled JUnit test classes |
| `target/generated-sources/` | Source produced by annotation processors or build plugins |
| `target/generated-test-sources/` | Generated sources used only by tests |
| `target/maven-status/` | Maven compiler bookkeeping about processed inputs and outputs |
| `target/surefire-reports/` | Human-readable and XML results from the test run |
| `target/backend-0.0.1-SNAPSHOT.jar` | Executable Spring Boot application artifact used by the Docker build |

Deleting `target/` is safe because the real Java and resource files remain under `src/`. `./mvnw clean` removes it, and the next build recreates it. Git ignores `**/target/` because committing machine-generated binaries and test reports would enlarge the repository, create noisy diffs, and risk publishing stale build output.

### `analytics`

| File | Responsibility |
| --- | --- |
| `ClickRecorder.java` | Queues asynchronous click inserts, exports persistence/drop/failure metrics, reports queue depth, and drains queued work during graceful shutdown |
| `LinkAnalyticsService.java` | Queries owner-scoped UTC click totals and constructs a complete daily time series |
| `LinkAnalyticsController.java` | Exposes owner-protected analytics with a 1-to-90-day range |

### `config`

| File | Responsibility |
| --- | --- |
| `AppConfig.java` | Creates the OTP `RestClient` with base URL, connection timeout, and read timeout |
| `SecurityConfig.java` | Defines stateless JWT security, issuer and audience validation, public routes, admin routes, redirect route matching, user-status checks, and JSON authentication errors |

### `controller`

| File | Responsibility |
| --- | --- |
| `AuthController.java` | OTP proxy endpoints plus signup and signin completion endpoints |
| `HealthController.java` | Lightweight application health and version response |
| `LinkController.java` | Public link-creation endpoint with optional authenticated ownership |
| `LinkManagementController.java` | Owner-scoped list, get, patch, and delete operations with pagination |
| `UserController.java` | Returns the current authenticated user's public profile |

### `dto`

| File | Responsibility |
| --- | --- |
| `AuthRequest.java` | Accepts the OTP verification token used to complete signup or signin |
| `AuthResponse.java` | Returns the application access token and public user information |
| `CreateLinkRequest.java` | Validates link creation input sizes and future expiration |
| `LinkResponse.java` | Stable API representation of a stored link |
| `OtpRequest.java` | Validates email and signup or signin purpose for OTP requests |
| `OtpVerifyRequest.java` | Validates email, purpose, and six-digit OTP input |
| `UpdateLinkRequest.java` | Parses partial JSON updates, rejects unknown fields, and validates expiration and active state |

### `entity`

| File | Responsibility |
| --- | --- |
| `User.java` | JPA mapping for user identity, role, status, and timestamps |
| `ShortLink.java` | JPA mapping for ownership, code, destination, title, active state, timestamps, and expiration |

### `exception`

| File | Responsibility |
| --- | --- |
| `GlobalExceptionHandler.java` | Converts validation, malformed JSON, conflicts, missing routes, unsupported methods, and unexpected errors into consistent JSON responses |

### `redirect`

| File | Responsibility |
| --- | --- |
| `RedirectController.java` | Resolves valid root-level short codes, returns `302`, and records `GET` clicks |
| `RedirectService.java` | Reads the cache or database, enforces active and expiration state, and validates stored destinations |
| `RedirectCache.java` | Implements Redis lookup, short leases, TTL-limited fills, graceful failure, and transaction-aware invalidation |

### `repository`

| File | Responsibility |
| --- | --- |
| `ConsumedTokenRepository.java` | Atomically marks OTP verification token IDs as consumed and supports expired-row deletion |
| `ShortLinkRepository.java` | Allocates sequence IDs, inserts links safely, resolves codes, and provides owner-scoped queries |
| `UserRepository.java` | Finds users and checks normalized email uniqueness |

### `security`

| File | Responsibility |
| --- | --- |
| `IpRateLimiter.java` | Uses an atomic Redis Lua script to count requests per hashed client IP and return limit, remaining, and retry-after values |
| `PublicRateLimitFilter.java` | Applies IP limits to public OTP requests and link creation, emits rate-limit headers, and returns HTTP `429` when exhausted |
| `JwtService.java` | Creates HS256 application access tokens with issuer, audience, user claims, token type, expiration, and unique ID |

### `service`

| File | Responsibility |
| --- | --- |
| `AuthService.java` | Completes signup and signin, consumes verification tokens once, and issues application JWTs |
| `ConsumedTokenCleanupJob.java` | Periodically deletes expired consumed-token rows so one-time token tracking does not grow forever |
| `LinkManagementService.java` | Lists links and performs owner-checked locked updates and deletion with cache invalidation |
| `LinkService.java` | Validates input, creates generated or custom links, handles collisions, and maps entities to API responses |
| `OtpClientService.java` | Proxies OTP requests and verification calls while converting upstream failures into API errors |
| `OtpVerificationService.java` | Independently validates OTP JWT signature, issuer, scope, purpose, email, expiration, and token ID |
| `UrlValidationService.java` | Validates destinations, aliases, expirations, reserved codes, and titles |
| `UserService.java` | Registers normalized users, loads signin users, and enforces active account status |

### `util`

| File | Responsibility |
| --- | --- |
| `Base62Encoder.java` | Converts non-negative numeric IDs to and from the case-sensitive Base62 alphabet |

### Backend tests

| File | Coverage |
| --- | --- |
| `Base62EncoderTest.java` | Known encodings, round trips, invalid characters, negative values, empty input, and overflow |
| `LinkServiceTest.java` | Generated links, owned aliases, conflicts, collision retries, retry limits, and pre-database URL rejection |
| `UrlValidationServiceTest.java` | Schemes, hosts, credentials, ports, length, control characters, aliases, reserved paths, and expiration |
| `RedirectCacheTest.java` | Cache hits, cache fills, Redis failure fallback, expired cache entries, missing links, and after-commit invalidation |
| `RedirectControllerTest.java` | `GET`, `HEAD`, location preservation, click behavior, missing links, disabled links, expired links, and invalid destinations |
| `JwtServiceTest.java` | HS256 signature, issuer, audience, subject, claims, expiration, unique token ID, decoder acceptance, wrong-audience rejection, and unsafe configuration |

The committed backend suite contains 53 JUnit test methods across these six test classes.

## Frontend file guide

| File | Responsibility |
| --- | --- |
| `frontend/public/index.html` | Accessible page structure for link creation, authentication, dashboard, editing, and analytics dialogs |
| `frontend/public/styles.css` | Responsive layout, color system, form controls, dashboard rows, dialogs, and analytics bars |
| `frontend/public/app.js` | API client, session handling, OTP flow, link creation, pagination, edit and delete actions, copying, and analytics rendering |
| `frontend/server.mjs` | Local static server and narrow reverse proxy for `/api/*`. It adds security headers and forwards selected request headers |
| `frontend/vercel.json` | Production `/api/*` rewrite to Render plus browser security headers for the Vercel deployment |
| `frontend/package.json` | Node version requirement and development and syntax-check scripts |
| `frontend/package-lock.json` | Reproducible npm metadata. It should remain committed even when the frontend has no external packages |

The frontend stores its access token in `sessionStorage`. Closing the tab clears a normal session. The token also has a server-enforced lifetime, currently 30 minutes by default.

## OTP service file guide

| File | Responsibility |
| --- | --- |
| `universal-email-otp/server.js` | Production-style Express entry point, health route, OTP router mounting, body limit, and graceful shutdown |
| `universal-email-otp/src/index.js` | OTP request and verification routes, HMAC hashing, attempt counting, JWT creation, and token-verification helper |
| `universal-email-otp/src/config.js` | Environment parsing and safe defaults for OTP, MongoDB, SMTP, and server settings |
| `universal-email-otp/src/email.js` | Nodemailer transport creation and text and HTML OTP email delivery |
| `universal-email-otp/src/store.js` | Development memory store and production MongoDB store with TTL and request indexes |
| `universal-email-otp/example/server.js` | Standalone integration example showing how another Express app can mount the module |
| `universal-email-otp/.env.example` | Safe configuration template with placeholder values |
| `universal-email-otp/package.json` | Package metadata, start scripts, Node requirement, and dependencies |
| `universal-email-otp/package-lock.json` | Exact dependency resolution for repeatable installs |
| `universal-email-otp/test/otp.test.js` | Six Node test-runner cases for success, reuse prevention, attempt exhaustion, resend cooldown, SMTP cleanup, expiry, and safe MongoDB updates |
| `universal-email-otp/README.md` | Focused documentation for reusing the OTP module outside this project |
| `universal-email-otp/LICENSE` | MIT license for the standalone OTP module |
| `universal-email-otp/node_modules/` | Locally installed dependencies. npm recreates this folder and Git should ignore it |

## Infrastructure and evidence file guide

| Path | Responsibility | Why it belongs in the repository |
| --- | --- | --- |
| `.github/workflows/ci.yml` | Defines all GitHub Actions checks | Makes verification repeatable on every push and pull request |
| `.env.example` | Lists safe local and cloud variable names with placeholder values | Documents configuration without publishing secrets |
| `.gitignore` | Excludes secrets, generated builds, dependencies, editor settings, logs, and OS files | Prevents accidental repository pollution and credential exposure |
| `.dockerignore` | Removes Git metadata, secrets, frontend files, local dependencies, build outputs, scripts, and results from the Docker build context | Produces a smaller and safer server image build |
| `Dockerfile` | Builds the Java JAR and production Node dependencies in separate stages, then assembles one runtime image | Makes the Render deployment deterministic |
| `deploy/start.sh` | Starts the loopback OTP process and public Spring process, monitors them, and handles shutdown signals | Supervises both application processes inside the combined container |
| `docker-compose.yml` | Starts local PostgreSQL 17 and Redis 7 with loopback-only ports, persistent PostgreSQL storage, restart policies, and health checks | Reproduces local infrastructure with one command |
| `scripts/load-tests/redirect_benchmark.py` | Generates controlled loopback redirect traffic, checks exact `302` locations, measures latency/throughput, and writes a report | Makes performance evidence reproducible instead of relying on an unsupported claim |
| `results/redis-warm.json` | Captures redirect behavior with a populated Redis cache | Provides the optimized read-path baseline |
| `results/postgres-only.json` | Captures redirect behavior when PostgreSQL services the read path | Quantifies database-only behavior |
| `results/redis-outage.json` | Captures redirect behavior while Redis is unavailable | Demonstrates correctness and reduced performance during cache failure |

The Python script and JSON results are not application runtime dependencies. They are engineering evidence. Keep them in Git so reviewers can inspect the test method and compare the recorded scenarios. New results should include the machine, date, worker count, duration, expected location, and software configuration so comparisons remain meaningful.

## Database design

```mermaid
erDiagram
    USERS ||--o{ SHORT_LINKS : owns
    SHORT_LINKS ||--o{ CLICK_EVENTS : receives
    SHORT_LINKS ||--o{ DAILY_LINK_STATS : summarizes

    USERS {
        bigint id PK
        varchar email UK
        varchar role
        varchar status
        timestamptz created_at
        timestamptz updated_at
    }

    SHORT_LINKS {
        bigint id PK
        bigint user_id FK
        varchar short_code UK
        text original_url
        varchar title
        boolean is_active
        timestamptz created_at
        timestamptz updated_at
        timestamptz expires_at
    }

    CLICK_EVENTS {
        bigint id PK
        bigint short_link_id FK
        timestamptz clicked_at
        text referrer
        text user_agent
        varchar country_code
        uuid request_id UK
    }

    DAILY_LINK_STATS {
        bigint short_link_id PK,FK
        date stat_date PK
        bigint click_count
    }

    CONSUMED_VERIFICATION_TOKENS {
        varchar token_hash PK
        timestamptz consumed_at
        timestamptz expires_at
    }
```

### Relational constraints

- User emails are unique, normalized, and limited to supported roles and statuses.
- Short codes are globally unique.
- Guest links may have a null `user_id`.
- Deleting a user is restricted while owned links remain.
- Deleting a short link cascades to click events and daily statistics.
- Click request IDs are unique for idempotent inserts.
- Consumed verification-token hashes are primary keys, which provides atomic one-time use.

### Current unused schema elements

`daily_link_stats` exists in the first migration, while the current analytics service queries `click_events` directly. The `referrer`, `user_agent`, and `country_code` columns also exist, while the current click recorder only writes the link ID, timestamp, and request ID. These fields can support a later analytics phase. If that phase is outside the intended scope, remove them through a new Flyway migration after deployment. Do not edit an already-applied migration.

## API reference

All JSON endpoints use `Content-Type: application/json`. Protected endpoints require the following header.

```http
Authorization: Bearer <application-access-token>
```

### Health

| Method and path | Access | Result |
| --- | --- | --- |
| `GET /api/health` | Public | Application name, version, state, and timestamp |
| `GET /actuator/health` | Public | Spring Boot health state |

### OTP proxy

#### Request a code

```http
POST /api/auth/otp/request
```

```json
{
  "email": "person@example.com",
  "purpose": "signup"
}
```

`purpose` must be `signup` or `signin`.

#### Verify a code

```http
POST /api/auth/otp/verify
```

```json
{
  "email": "person@example.com",
  "purpose": "signup",
  "code": "042817"
}
```

The response includes a short-lived `verificationToken`. That token completes signup or signin and is different from the application access token.

### Authentication completion

#### Signup

```http
POST /api/auth/signup
```

```json
{
  "verificationToken": "<otp-verification-token>"
}
```

The endpoint returns `201 Created` and an application access token.

#### Signin

```http
POST /api/auth/signin
```

```json
{
  "verificationToken": "<otp-verification-token>"
}
```

The endpoint returns `200 OK` and an application access token.

### Current user

| Method and path | Access | Result |
| --- | --- | --- |
| `GET /api/users/me` | Authenticated | Current user ID, email, role, status, and creation time |

### Create a link

```http
POST /api/v1/links
```

Authentication is optional. A valid JWT assigns the link to that user. A request without a JWT creates a guest link.

```json
{
  "originalUrl": "https://example.com/article?id=42",
  "customAlias": "project-notes",
  "title": "Project notes",
  "expiresAt": "2027-01-01T00:00:00Z"
}
```

Only `originalUrl` is required.

### Manage owned links

| Method and path | Access | Result |
| --- | --- | --- |
| `GET /api/v1/links?page=0&size=20` | Authenticated | Owner's paginated links, newest first |
| `GET /api/v1/links/{id}` | Authenticated owner | One owned link |
| `PATCH /api/v1/links/{id}` | Authenticated owner | Updated owned link |
| `DELETE /api/v1/links/{id}` | Authenticated owner | `204 No Content` |

Patch accepts one or more of the following fields.

```json
{
  "title": "Updated title",
  "expiresAt": "2027-06-01T00:00:00Z",
  "active": false
}
```

Use `null` for `title` or `expiresAt` to clear that value.

### Analytics

| Method and path | Access | Result |
| --- | --- | --- |
| `GET /api/v1/links/{id}/analytics?days=30` | Authenticated owner | UTC daily counts and total clicks |

`days` must be between 1 and 90.

### Redirect

| Method and path | Access | Result |
| --- | --- | --- |
| `GET /{shortCode}` | Public | `302 Found` and records a click |
| `HEAD /{shortCode}` | Public | `302 Found` without recording a click |

Unknown codes return `404 Not Found`. Disabled and expired links return `410 Gone`.

### Common response codes

| Status | Meaning in this project |
| ---: | --- |
| `200 OK` | Read, signin, OTP request, OTP verification, update, or analytics succeeded |
| `201 Created` | Signup or link creation succeeded |
| `204 No Content` | Owned link deletion succeeded |
| `302 Found` | Short code resolved and the client should follow the `Location` header |
| `400 Bad Request` | JSON, email, OTP, URL, alias, title, expiration, or pagination input is invalid |
| `401 Unauthorized` | A protected endpoint did not receive a valid application access token |
| `403 Forbidden` | The authenticated account lacks permission |
| `404 Not Found` | A route, link, or owned resource does not exist |
| `409 Conflict` | A requested custom alias or unique account value conflicts with existing data |
| `410 Gone` | A short link exists but is disabled or expired |
| `429 Too Many Requests` | An OTP, attempt, resend, hourly, or IP rate limit was exhausted |
| `500 Internal Server Error` | An unexpected server-side failure occurred without exposing sensitive details |
| `502 Bad Gateway` | The backend could not obtain a valid response from the OTP process |
| `503 Service Unavailable` | Email delivery is not configured or a short code could not be allocated after bounded retries |

IP-limited responses include `X-RateLimit-Limit` and `X-RateLimit-Remaining`. A rejected request also includes `Retry-After` in seconds. Authentication and link-creation responses use `Cache-Control: no-store` where sensitive or user-specific data must not be cached.

## Configuration reference

### Root backend environment

Create a root `.env` file for local development. Keep it outside Git.

```dotenv
DB_NAME=urlshortener
DB_USERNAME=urladmin
DB_PASSWORD=replace-with-a-strong-local-password

APP_BASE_URL=http://localhost:8080
OTP_SERVICE_URL=http://127.0.0.1:4000
OTP_JWT_SECRET=replace-with-a-random-secret-of-at-least-32-bytes
APP_JWT_SECRET=replace-with-a-different-random-secret-of-at-least-32-bytes
APP_JWT_AUDIENCE=url-shortener-api
APP_JWT_EXPIRATION_SECONDS=1800

OTP_REQUEST_IP_LIMIT=5
OTP_REQUEST_IP_WINDOW_SECONDS=600
LINK_CREATION_IP_LIMIT=30
LINK_CREATION_IP_WINDOW_SECONDS=60

APP_ANALYTICS_QUEUE_CAPACITY=4096
APP_ANALYTICS_SHUTDOWN_WAIT_SECONDS=10
```

| Variable | Used by | Meaning |
| --- | --- | --- |
| `DB_NAME` | Backend and Docker Compose | PostgreSQL database name |
| `DB_USERNAME` | Backend and Docker Compose | PostgreSQL login role |
| `DB_PASSWORD` | Backend and Docker Compose | PostgreSQL password |
| `APP_BASE_URL` | Backend | Public origin used to construct short URLs |
| `OTP_SERVICE_URL` | Backend | Origin of the OTP service |
| `OTP_JWT_SECRET` | Backend and OTP service | Shared secret used only for OTP verification tokens |
| `APP_JWT_SECRET` | Backend | Separate secret used for application access tokens |
| `APP_JWT_AUDIENCE` | Backend | Audience claim issued in and required from application access tokens |
| `APP_JWT_EXPIRATION_SECONDS` | Backend | Access-token lifetime from 1 to 3,600 seconds |
| `OTP_REQUEST_IP_LIMIT` | Backend | Maximum public OTP requests allowed from one client address per window; default `5` |
| `OTP_REQUEST_IP_WINDOW_SECONDS` | Backend | Public OTP IP-limit window; default `600` seconds |
| `LINK_CREATION_IP_LIMIT` | Backend | Maximum public link-creation requests from one client address per window; default `30` |
| `LINK_CREATION_IP_WINDOW_SECONDS` | Backend | Link-creation IP-limit window; default `60` seconds |
| `APP_ANALYTICS_QUEUE_CAPACITY` | Backend | Bounded click-event queue capacity; default `4096` |
| `APP_ANALYTICS_SHUTDOWN_WAIT_SECONDS` | Backend | Maximum analytics queue-drain wait during shutdown; default `10` seconds |

Spring Boot also accepts standard environment overrides such as the following.

| Variable | Deployment use |
| --- | --- |
| `PORT` | Public backend port assigned by Render and consumed by `application.yml`/the startup script |
| `SERVER_PORT` | Standard Spring override when running outside the supplied container script |
| `SPRING_DATASOURCE_URL` | Full JDBC PostgreSQL URL |
| `SPRING_DATASOURCE_USERNAME` | Hosted PostgreSQL username |
| `SPRING_DATASOURCE_PASSWORD` | Hosted PostgreSQL password |
| `SPRING_DATA_REDIS_URL` | Redis URL including TLS scheme and credentials |
| `URL_SHORTENER_REDIRECT_CACHE_TTL_SECONDS` | Cache TTL override |
| `SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE` | Connection pool limit for a small hosted database |
| `SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE` | Minimum idle connections |

### OTP service environment

Copy `universal-email-otp/.env.example` to `universal-email-otp/.env` and replace all placeholders.

```dotenv
PORT=4000
NODE_ENV=development

SMTP_HOST=smtp.example.com
SMTP_PORT=587
SMTP_SECURE=false
SMTP_USER=your-smtp-user
SMTP_PASS=your-smtp-password-or-key
MAIL_FROM="Shortlink <verified-sender@example.com>"

OTP_JWT_SECRET=use-the-same-otp-secret-as-the-backend

MONGODB_URI=mongodb://127.0.0.1:27017
MONGODB_DATABASE=universal_otp

OTP_TTL_SECONDS=300
OTP_RESEND_COOLDOWN_SECONDS=60
OTP_MAX_ATTEMPTS=5
OTP_REQUEST_LIMIT_PER_HOUR=10
VERIFICATION_TOKEN_TTL_SECONDS=600
```

Production sets `NODE_ENV=production`. The service then refuses to start without `MONGODB_URI`, preventing accidental use of volatile memory storage.

### Generate secrets

Run the command twice and use different results.

```bash
node -e "console.log(require('crypto').randomBytes(48).toString('hex'))"
```

One result becomes `OTP_JWT_SECRET` in both services. The other becomes `APP_JWT_SECRET` in the Spring backend.

## Local setup

### Requirements

- Java Development Kit 21
- Maven is optional because the repository includes Maven Wrapper scripts
- Node.js 20 or newer
- npm
- Docker Desktop with Docker Compose
- Python 3.10 or newer for the benchmark script
- An SMTP account or relay for real OTP email delivery

### 1. Clone the repository

```bash
git clone https://github.com/SwaroopParwadi/distributed-url-shortener.git
cd distributed-url-shortener
```

### 2. Create the root environment file

Create `.env` in the repository root with the backend values shown in [Root backend environment](#root-backend-environment).

### 3. Start PostgreSQL and Redis

The current `docker-compose.yml` contains both PostgreSQL and Redis.

```bash
docker compose up -d postgres redis
docker compose ps
```

PostgreSQL and Redis are published only on loopback (`127.0.0.1:5432` and `127.0.0.1:6379`), so they are available to local processes without being exposed on other network interfaces. Verify Redis with `docker exec url-shortener-redis redis-cli ping`; the expected response is `PONG`.

The backend still resolves redirects through PostgreSQL when Redis is stopped. Cache rate limiting fails open when Redis is unavailable so an optional cache outage does not make the main API unavailable. Cache-related behavior and the warm-cache benchmark require Redis.

### 4. Configure and start the OTP service

```bash
cd universal-email-otp
cp .env.example .env
npm ci
npm start
```

Windows PowerShell can create the environment file with the following command.

```powershell
Copy-Item .env.example .env
```

Expected health check.

```bash
curl http://127.0.0.1:4000/health
```

### 5. Start the Spring Boot backend

Open another terminal in `backend`.

Linux or macOS:

```bash
./mvnw spring-boot:run
```

Windows PowerShell:

```powershell
.\mvnw.cmd spring-boot:run
```

Flyway applies migrations automatically. JPA then validates that the entity mappings match the resulting schema.

Expected health checks.

```bash
curl http://127.0.0.1:8080/api/health
curl http://127.0.0.1:8080/actuator/health
```

### 6. Start the frontend

Open another terminal in `frontend`.

```bash
npm run check
npm run dev
```

Open [http://127.0.0.1:5173](http://127.0.0.1:5173).

The local frontend server proxies `/api/*` to `BACKEND_URL`, which defaults to `http://127.0.0.1:8080`. Override it when needed.

```bash
BACKEND_URL=http://127.0.0.1:8080 npm run dev
```

PowerShell uses the following form.

```powershell
$env:BACKEND_URL = "http://127.0.0.1:8080"
npm run dev
```

## Running the application

### Guest flow

1. Open the frontend.
2. Enter an HTTP or HTTPS destination.
3. Add optional title, alias, or expiration values.
4. Select **Shorten link**.
5. Copy or open the returned URL.

The link remains a guest link when no valid application token accompanies creation. Guest links cannot later appear in a user dashboard with the current data model.

### Account flow

1. Select **Create account**.
2. Enter an email address.
3. Enter the six-digit code received by email.
4. The frontend verifies the OTP and completes signup.
5. Create links while signed in to assign them to the account.
6. Open **My links** to edit, disable, delete, or inspect analytics.

### Stop local infrastructure

```bash
docker compose down
```

Use `docker compose down -v` only when the local PostgreSQL data can be permanently discarded.

## Testing

### Backend tests

```bash
cd backend
./mvnw test
```

Windows PowerShell uses `.\mvnw.cmd test`.

Create a deployable JAR after tests pass.

```bash
./mvnw clean package
```

The packaged JAR and test reports appear under `backend/target/`.

The current backend suite contains **53 JUnit test methods**:

| Test class | Test methods |
| --- | ---: |
| `Base62EncoderTest` | 10 |
| `UrlValidationServiceTest` | 20 |
| `LinkServiceTest` | 6 |
| `RedirectCacheTest` | 6 |
| `RedirectControllerTest` | 7 |
| `JwtServiceTest` | 4 |
| **Total** | **53** |

### Frontend syntax check

```bash
cd frontend
npm run check
```

### OTP service

```bash
cd universal-email-otp
npm ci
npm test
```

The committed OTP suite contains **6 passing tests** using Node's built-in test runner:

- Requests and verifies an OTP, then prevents code reuse.
- Counts incorrect attempts and deletes the OTP at the configured limit.
- Rejects another request during the resend cooldown.
- Deletes a stored OTP when SMTP delivery fails.
- Rejects and deletes an expired OTP.
- Confirms that MongoDB updates never attempt to write the immutable `_id` field.

## Continuous integration

`.github/workflows/ci.yml` runs for every push and pull request. Its jobs are intentionally separated so a failure identifies the affected layer quickly.

| Job | What it verifies |
| --- | --- |
| Repository Safety Check | Rejects tracked real `.env` files, Maven `target/`, and npm `node_modules/` folders |
| Spring Boot Tests | Installs Temurin Java 21, enables the Maven Wrapper, and runs the complete backend test suite |
| Email OTP Tests | Installs Node.js 20 dependencies with `npm ci` and runs `npm test` |
| Frontend Syntax Check | Installs Node.js 20 dependencies and checks `server.mjs` and `public/app.js` syntax |

The workflow uses read-only repository permissions, job timeouts, dependency caching, and concurrency cancellation so a newer push can replace an obsolete in-progress run.

## Redirect benchmark

`scripts/load-tests/redirect_benchmark.py` measures redirect correctness, throughput, and successful-request latency. It accepts only loopback base URLs to prevent accidental load generation against remote systems.

The script performs warmup requests, starts concurrent workers together, does not follow redirects, checks the exact `Location` header, and writes a JSON report. A run fails when the error rate exceeds the configured threshold.

### Example command

```bash
python scripts/load-tests/redirect_benchmark.py \
  --code 4C92 \
  --expected-location https://example.com/phase8 \
  --label redis-warm \
  --output results/redis-warm.json
```

PowerShell example.

```powershell
python .\scripts\load-tests\redirect_benchmark.py `
  --code 4C92 `
  --expected-location https://example.com/phase8 `
  --label redis-warm `
  --output results/redis-warm.json
```

### Recorded results

The committed reports contain local results with 20 workers over 20 seconds.

| Scenario | Successful redirects | Requests per second | p50 | p95 | p99 | Error rate |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| PostgreSQL only | 10,101 | 504.54 | 31.641 ms | 71.784 ms | 226.223 ms | 0% |
| Redis warm | 13,800 | 689.04 | 22.549 ms | 64.990 ms | 115.716 ms | 0% |
| Redis outage fallback | 6,846 | 341.63 | 48.015 ms | 125.532 ms | 242.464 ms | 0% |

In this local run, the warm Redis path delivered about 36.57% more requests per second than the PostgreSQL-only run. Median latency decreased by about 28.73%, and p99 latency decreased by about 48.85%. The Redis-outage scenario remained correct with 0% errors, while repeated failed cache connections reduced throughput.

These measurements describe one local machine and one dataset. They are reproducible evidence rather than universal production capacity claims.

### Reproduce the outage scenario

```powershell
docker stop url-shortener-redis
try {
  python .\scripts\load-tests\redirect_benchmark.py `
    --code 4C92 `
    --expected-location https://example.com/phase8 `
    --label redis-outage `
    --output results/redis-outage.json
} finally {
  docker start url-shortener-redis
}
```

## Production deployment

The deployed portfolio architecture keeps the browser frontend static and co-locates the two server processes in one Render container. The Java backend is the public service, while the Node OTP process listens only on the container loopback interface. This arrangement preserves a clear service boundary while using one compute instance and avoiding a second cold start.

| Project part | Production provider | Deployment role |
| --- | --- | --- |
| Frontend files | Vercel Hobby | Static assets and an external `/api/*` rewrite |
| Spring backend and OTP process | One Render Free web service | Public API, redirects, and private loopback OTP service |
| PostgreSQL | Neon Free | Users, links, click events, and consumed tokens |
| Redis | Upstash Redis Free | Redirect cache |
| MongoDB | MongoDB Atlas Free cluster | OTP records and request history |
| Email | Brevo Free transactional SMTP | OTP delivery through port `2525` |
| Source and CI | GitHub | Repository, pull requests, and automated checks |

### Why one Render service

The selected no-cost hosting tier provides limited compute allocation. Running Spring Boot and the OTP process in one supervised container avoids allocating a second always-on web service. The deployment still preserves process separation: Spring owns the public port, while Node listens only on a private loopback port.

Free Render services can spin down after inactivity and require a cold start on the next request. Co-locating the backend and OTP service makes them wake together. The service filesystem is not treated as durable storage, so PostgreSQL, Redis, and MongoDB state remain in Neon, Upstash, and Atlas.

### Production request path

```mermaid
flowchart TD
    User[Visitor]
    Vercel[Vercel static frontend]
    Render[Render container]
    Backend[Spring Boot process]
    OTP[Node OTP process]
    Data[Neon, Upstash, Atlas]

    User --> Vercel
    Vercel -->|External API rewrite| Render
    User -->|Public short link| Render
    Render --> Backend
    Backend -->|Loopback port 4000| OTP
    Backend --> Data
    OTP --> Data
```

### Frontend deployment on Vercel

1. Import the GitHub repository into Vercel.
2. Set the project root to `frontend`.
3. Select **Other** as the framework preset.
4. Leave the build command empty.
5. Set the output directory to `public`.
6. Commit `frontend/vercel.json`, then deploy.

```json
{
  "rewrites": [
    {
      "source": "/api/:path*",
      "destination": "https://distributed-url-shortener-sn5y.onrender.com/api/:path*"
    }
  ],
  "headers": [
    {
      "source": "/(.*)",
      "headers": [
        {
          "key": "X-Content-Type-Options",
          "value": "nosniff"
        },
        {
          "key": "Referrer-Policy",
          "value": "strict-origin-when-cross-origin"
        }
      ]
    }
  ]
}
```

The rewrite keeps browser API calls same-origin and avoids adding browser CORS rules to the backend. Do not enable CDN caching for authenticated API responses.

### Backend and OTP deployment on Render

The committed root multi-stage `Dockerfile` and `deploy/start.sh` perform the following work.

1. Build `backend` with Maven and Java 21.
2. Install production OTP dependencies with `npm ci --omit=dev`.
3. Copy the Spring Boot JAR, Node runtime, OTP source, and OTP dependencies into the final image.
4. Start the Node OTP service on `127.0.0.1:4000`.
5. Start the Spring Boot JAR on Render's assigned public port.
6. Monitor both processes and terminate the companion process if either exits.
7. Use `tini` as PID 1 so container signals and child-process reaping behave correctly.

Use `/actuator/health` as the Render health-check path.

The production service uses the following variable shape. Replace every placeholder and never copy the variable name, quotation marks, or `.env` syntax into a Render value field.

```dotenv
APP_BASE_URL=https://distributed-url-shortener-sn5y.onrender.com
OTP_SERVICE_URL=http://127.0.0.1:4000
OTP_INTERNAL_PORT=4000

SPRING_DATASOURCE_URL=jdbc:postgresql://<neon-host>/<database>?sslmode=require
SPRING_DATASOURCE_USERNAME=<neon-user>
SPRING_DATASOURCE_PASSWORD=<neon-password>
SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE=5
SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE=0

SPRING_DATA_REDIS_URL=rediss://default:<upstash-password>@<upstash-host>:<port>
URL_SHORTENER_REDIRECT_CACHE_TTL_SECONDS=300

APP_JWT_SECRET=<random-app-secret>
APP_JWT_AUDIENCE=url-shortener-api
APP_JWT_EXPIRATION_SECONDS=1800
OTP_JWT_SECRET=<random-otp-secret>

OTP_REQUEST_IP_LIMIT=5
OTP_REQUEST_IP_WINDOW_SECONDS=600
LINK_CREATION_IP_LIMIT=30
LINK_CREATION_IP_WINDOW_SECONDS=60

APP_ANALYTICS_QUEUE_CAPACITY=4096
APP_ANALYTICS_SHUTDOWN_WAIT_SECONDS=10

NODE_ENV=production
MONGODB_URI=<atlas-connection-string>
MONGODB_DATABASE=universal_otp

SMTP_HOST=smtp-relay.brevo.com
SMTP_PORT=2525
SMTP_SECURE=false
SMTP_USER=<brevo-smtp-login>
SMTP_PASS=<brevo-smtp-key>
MAIL_FROM=Shortlink <verified-sender@example.com>

OTP_TTL_SECONDS=300
OTP_RESEND_COOLDOWN_SECONDS=60
OTP_MAX_ATTEMPTS=5
OTP_REQUEST_LIMIT_PER_HOUR=10
VERIFICATION_TOKEN_TTL_SECONDS=600
```

Render supplies `PORT` to the container. `deploy/start.sh` gives that value to Spring Boot and independently supplies `OTP_INTERNAL_PORT` to Node. Do not manually set `PORT=4000`, because that would make the public Java process and private OTP process compete for the same port. The startup script currently uses a conservative Java heap (`-Xms64m`, `-Xmx300m`) and the serial garbage collector for the small container.

### PostgreSQL on Neon

1. Create a free Neon project near the Render region.
2. Copy the connection details.
3. Use the JDBC form in `SPRING_DATASOURCE_URL`.
4. Require TLS with `sslmode=require`.
5. Let Flyway create the schema on the first backend startup.
6. Keep the Hikari pool small for free-tier connection limits.

The JDBC URL must contain only the host, database, and JDBC query parameters. Keep the username and password in their separate variables.

```dotenv
SPRING_DATASOURCE_URL=jdbc:postgresql://<neon-host>/neondb?sslmode=require
SPRING_DATASOURCE_USERNAME=<neon-role>
SPRING_DATASOURCE_PASSWORD=<neon-password>
```

Do not convert a `postgresql://user:password@host/database?...` URI by simply adding `jdbc:`. Embedded credentials make the driver interpret part of the password or hostname as a port. Also avoid appending `/neondb?sslmode=require` twice.

### Redis on Upstash

1. Create one free Redis database near the backend.
2. Copy its TLS endpoint and password.
3. Configure `SPRING_DATA_REDIS_URL` with the `rediss://` scheme.
4. Start with a 300-second redirect TTL to reduce command use.
5. Verify Redis-outage fallback after deployment in a staging environment. Do not run the repository load generator against the public URL because the script intentionally blocks remote targets.

The Render value must be the raw URI only:

```dotenv
SPRING_DATA_REDIS_URL=rediss://default:<token>@<host>:6379
```

Do not paste `REDIS_URL=`, `SPRING_DATA_REDIS_URL=`, or surrounding quotation marks into the value field. Spring rejects values shaped like `REDIS_URL="rediss://..."` as invalid Redis URLs.

### MongoDB on Atlas

1. Create an Atlas Free cluster.
2. Create a least-privilege database user.
3. Configure network access for the Render service.
4. Set `MONGODB_URI` and `MONGODB_DATABASE`.
5. Confirm creation of `email_otps` and `email_otp_requests` indexes after the OTP process starts.

Use the Atlas database user's username and password, not the Atlas website login. Percent-encode reserved characters in the URI password, grant the user read/write access to the OTP database, and permit network traffic from the deployed service. A startup message containing `bad auth : authentication failed` normally indicates that the database credentials in `MONGODB_URI` do not match the Atlas database user.

### Email through Brevo

Render free web services block outbound SMTP ports `25`, `465`, and `587`. Brevo supports alternative port `2525`, so the deployment must use `SMTP_PORT=2525`. Use a Brevo SMTP key in `SMTP_PASS`, verify the sender, and keep the key out of Git.

### Custom domains

A clean production layout uses separate subdomains.

```text
app.example.com   → Vercel frontend
s.example.com     → Render backend and public short links
```

Set `APP_BASE_URL=https://s.example.com`. Update the Vercel rewrite destination to the same backend origin.

### Current free-plan references

- [Vercel Hobby plan](https://vercel.com/docs/plans/hobby)
- [Vercel external rewrites](https://vercel.com/docs/routing/rewrites)
- [Render free services](https://render.com/docs/free)
- [Render Docker deployment](https://render.com/docs/docker)
- [Render web-service port binding](https://render.com/docs/web-services)
- [Neon](https://neon.com/)
- [Upstash Redis pricing](https://upstash.com/pricing/redis)
- [MongoDB Atlas Free cluster](https://www.mongodb.com/docs/atlas/tutorial/deploy-free-tier-cluster/)
- [Brevo SMTP ports](https://help.brevo.com/hc/en-us/articles/10905415650322-Which-SMTP-port-should-I-use-Port-587-465-or-2525)
- [Brevo plans](https://help.brevo.com/hc/en-us/articles/208589409-About-Brevo-s-pricing-plans)

Free plans and quotas change. Recheck each linked provider before deployment.

## Completed production hardening

The following work was completed before the public deployment.

| Improvement | Final implementation |
| --- | --- |
| Safe MongoDB updates | `MongoOtpStore.put` copies the document and removes `_id` before `$set`, preventing immutable-field errors after an incorrect OTP attempt |
| Repeatable deployment | A multi-stage root `Dockerfile`, `.dockerignore`, and `deploy/start.sh` build and supervise Spring Boot plus the private OTP process |
| Static production routing | `frontend/vercel.json` rewrites `/api/*` to the Render backend and adds response security headers |
| Complete local infrastructure | Root Docker Compose starts loopback-only PostgreSQL and Redis with health checks |
| Expired token cleanup | `@EnableScheduling` activates `ConsumedTokenCleanupJob`, which deletes expired one-time verification-token records hourly after an initial delay |
| OTP regression coverage | Six Node tests cover success, reuse, attempt limits, cooldown, delivery failure cleanup, expiration, and Mongo `_id` safety |
| Public endpoint throttling | Redis-backed IP rate limits protect OTP request and link-creation endpoints and emit `X-RateLimit-*` plus `Retry-After` headers |
| Consistent update validation | Link title and expiry updates reuse `UrlValidationService` rules used during creation |
| JWT audience binding | Application tokens include `aud=url-shortener-api`, and the decoder rejects tokens issued for another audience |
| Observable analytics queue | Micrometer records persisted, failed, dropped, and queued click-event metrics |
| Graceful termination | Spring graceful shutdown, bounded lifecycle time, analytics queue draining, Node shutdown, `tini`, and process supervision reduce shutdown loss and orphaned processes |
| Contributor consistency | Maven Wrapper scripts support Windows and Unix-like environments |
| Automated checks | GitHub Actions runs repository safety, backend, OTP, and frontend jobs on pushes and pull requests |
| Production services | Vercel, Render, Neon, Upstash, MongoDB Atlas, and Brevo are connected and the application is deployed |

### Additional test coverage worth adding

- Full signup and signin integration tests
- Verification-token reuse and transaction rollback tests
- User blocking and role authorization tests
- Link ownership isolation tests
- Concurrent custom-alias creation tests
- Link management cache invalidation tests
- Analytics date-boundary and ownership tests
- Flyway migration test against real PostgreSQL
- Redis integration test using Testcontainers
- MongoDB OTP tests using a disposable test database
- Browser-level authentication and dashboard tests
- Deployment smoke tests against health, signup, link creation, redirect, and analytics flows

## Security design

### Implemented controls

- HTTP and HTTPS destination allowlist
- Rejection of URL credentials, backslashes, invalid ports, and control characters
- Reserved short-code names
- Server-side ownership checks
- Stateless JWT authentication
- JWT issuer, audience, signature, expiration, token type, subject, and account-state validation
- Separate OTP and application secrets
- HMAC-hashed OTP storage
- Constant-time OTP hash comparison
- OTP expiration, resend cooldown, hourly request limit, and attempt limit
- Redis-backed hashed-IP limits for OTP requests and public link creation
- One-time OTP verification-token consumption
- Generic OTP request responses for policy-hook rejection
- No-store headers on authentication and redirect responses
- Local frontend Content Security Policy plus MIME-sniffing protection; Vercel also sets MIME and referrer-policy headers
- Parameterized SQL and repository queries
- Database uniqueness, check constraints, and foreign keys
- Sanitized global error messages
- Scheduled removal of expired consumed-token rows
- Graceful application and queue shutdown

### Deployment controls

- Keep every `.env` file out of Git.
- Store secrets only in provider environment settings.
- Use HTTPS for every public origin.
- Use least-privilege database users.
- Enable SPF, DKIM, and DMARC for the sender domain.
- Rotate any secret that was ever committed or shared publicly.
- Enable GitHub secret scanning and dependency alerts.
- Add edge rate limits and abuse monitoring.
- Back up PostgreSQL before schema changes.
- Avoid logging OTP values, SMTP credentials, JWTs, or database connection strings.

## Known limitations

- Free Render services sleep after inactivity, so the first request can have a cold-start delay.
- Spring Boot and the OTP service share one Render container and cannot be scaled independently in the current no-cost deployment.
- Guest links cannot be claimed by an account later.
- The frontend stores access tokens in `sessionStorage`.
- Analytics writes are best-effort and can be dropped under sustained overload, although dropped events are now measured.
- Referrer, user-agent, and country fields are not currently populated.
- The daily aggregate table is not currently used.
- The Redis IP limiter deliberately fails open during a Redis outage to preserve API availability.
- OTP storage also enforces limits by normalized email and purpose; sophisticated distributed abuse protection or CAPTCHA is not implemented.
- Public users can request custom aliases, so stronger account-only alias policy may be appropriate for a larger public service.
- The committed tests are primarily unit and component tests; full browser and disposable-cloud integration suites are still future work.
- There is no admin user interface.
- There is no custom-domain management interface.
- There is no QR-code output, bulk link creation, or CSV analytics export.

## Repository cleanup

### Safe to remove and regenerate

| Path | Reason | Regeneration command |
| --- | --- | --- |
| `backend/target/` | Maven build output, compiled classes, copied resources, and test reports | `./mvnw clean package` or `.\mvnw.cmd clean package` |
| `universal-email-otp/node_modules/` | Installed npm dependencies | `npm ci` |
| Frontend `node_modules/` if created later | Installed npm dependencies | `npm ci` |
| Local log files and coverage output | Generated diagnostics | Recreated by the relevant tool |

Deleting `backend/target/` does not remove source code, migrations, or tests. Maven recreates it during compilation, testing, and packaging. Keep `target/` in the root `.gitignore`.

### Never commit

- Root `.env`
- `universal-email-otp/.env`
- Database passwords
- JWT secrets
- MongoDB connection strings
- Redis passwords
- SMTP credentials
- Provider deployment tokens

### Keep in Git

| Path | Reason |
| --- | --- |
| `scripts/load-tests/redirect_benchmark.py` | Makes performance claims reproducible |
| `results/*.json` | Provides portfolio evidence for the measured scenarios |
| Every `package-lock.json` | Preserves dependency resolution |
| Flyway migrations | Defines and versions the database schema |
| `.env.example` | Documents required configuration without secrets |
| Tests | Demonstrates correctness and prevents regressions |
| `universal-email-otp/example/` | Shows reuse of the standalone OTP module |

### Optional simplification

`ShortLinkRepository.existsByShortCode` is currently unused. It can be removed after confirming no later branch calls it. `daily_link_stats` and the unused click metadata columns can also be removed through a new migration if aggregated and enriched analytics are outside the roadmap.

The custom `/api/health` endpoint and Spring Actuator health endpoint overlap in purpose, while each serves a reasonable audience. The custom endpoint is readable by portfolio reviewers, and Actuator is suitable for hosting health checks. Keeping both is acceptable.

## Future improvements

### Reliability

- Durable click-event queue or transactional outbox
- Dead-letter handling and replay for analytics writes
- Retry policy with bounded backoff for transient OTP calls
- Circuit breaker and cache-failure metrics
- Database backups and restore drills

### Product

- Claim guest links after signup
- QR codes
- Tags and folders
- Bulk creation and export
- Custom domains
- Rich referrer and device analytics
- Account deletion and data export
- Admin dashboard and abuse controls

### Engineering

- Extend GitHub Actions with container builds, dependency scanning, and deployment smoke tests
- Testcontainers for PostgreSQL, Redis, and MongoDB integration tests
- OpenAPI documentation
- Structured logs and distributed tracing
- Infrastructure-as-code deployment definitions
- Versioned API documentation and changelog

### AWS-oriented evolution

For an AWS-focused architecture discussion, the static frontend can map to S3 and CloudFront, the container to ECS or App Runner, PostgreSQL to RDS, Redis to ElastiCache, secrets to Secrets Manager, and metrics to CloudWatch. Those managed services may incur charges, so the recommended live portfolio deployment uses the free providers documented above.

## Troubleshooting

### Frontend reports that it cannot reach the server

1. For local development, confirm the backend health endpoint responds on port `8080`.
2. Confirm local `BACKEND_URL` points to the backend origin.
3. Confirm the local frontend was opened through `http://127.0.0.1:5173` instead of opening `index.html` directly.
4. For Vercel, inspect `frontend/vercel.json` and confirm the rewrite destination is the current Render origin.
5. Open the Render health endpoint first to wake a sleeping free instance, then retry the frontend request.
6. Inspect the browser Network tab, local frontend terminal, Vercel deployment log, and Render log for the failing request.

### Render displays “Service waking up”

This is expected after inactivity on a sleeping free instance. Leave the page open or retry `/api/health` after the service finishes starting. A successful startup includes messages equivalent to `Tomcat started` and `Started UrlShortenerApplication`. If the wake page remains for an unusually long time, inspect the newest Render logs rather than repeatedly changing working environment variables.

### Render cannot detect an open port

1. Do not set `PORT=4000`; Render assigns `PORT` to the public Java process.
2. Keep `OTP_INTERNAL_PORT=4000` and `OTP_SERVICE_URL=http://127.0.0.1:4000`.
3. Confirm the Docker service uses the root `Dockerfile`.
4. Check whether either child process exited. `deploy/start.sh` deliberately stops the other process when one fails.
5. Look for PostgreSQL, Redis, or MongoDB startup failures before the Tomcat port-binding message.

### Backend reports that it cannot connect to the OTP service

1. Confirm the OTP health endpoint responds on port `4000`.
2. Confirm `OTP_SERVICE_URL=http://127.0.0.1:4000` for local use.
3. Confirm both services use the same `OTP_JWT_SECRET`.
4. Confirm the OTP process successfully connected to MongoDB when `NODE_ENV=production`.

### OTP email is not sent

1. Confirm all SMTP variables are populated in `universal-email-otp/.env`.
2. Use an SMTP key or app password rather than an account password.
3. Confirm the sender is verified by the provider.
4. Confirm the port is allowed by the hosting provider.
5. Use Brevo port `2525` on Render Free.

### Backend cannot connect to PostgreSQL

1. Run `docker compose ps`.
2. Confirm `DB_NAME`, `DB_USERNAME`, and `DB_PASSWORD` match the Compose environment.
3. Inspect container logs with `docker compose logs postgres`.
4. For hosted PostgreSQL, verify `SPRING_DATASOURCE_URL`, TLS requirements, and network access.
5. Keep the Neon username and password in their separate variables; do not embed them inside the JDBC URL.
6. Verify that the database path and query string occur only once.

### Spring reports an invalid Redis URL

The value must look like `rediss://default:<token>@<host>:6379`. In the Render value field, remove `REDIS_URL=`, `SPRING_DATA_REDIS_URL=`, quotation marks, and surrounding whitespace. Variable names belong in the key column, not inside the value.

### OTP service reports MongoDB authentication failure

1. Open Atlas **Database Access** and verify the database user exists.
2. Reset that database user's password if necessary.
3. Percent-encode reserved characters before placing the password in `MONGODB_URI`.
4. Confirm the user's role grants read/write access to the configured database.
5. Confirm Atlas Network Access permits the Render service.
6. Update `MONGODB_URI` in Render and redeploy; never publish the URI in logs or Git.

### Redirects work while Redis appears unavailable

This behavior is expected. Redis is an optimization in the current design. The redirect service falls back to PostgreSQL when cache access fails. Throughput and latency can decrease until Redis recovers.

### Flyway validation fails

Do not manually edit an applied migration. Restore the original migration and add a new versioned migration such as `V3__description.sql` for the required schema change.

### GitHub Actions reports an invalid workflow at line 1

`.github/workflows/ci.yml` must contain YAML, not a pasted folder tree or Markdown code fence. Its first line should be `name: Project CI`. Validate indentation, commit the corrected file, and push again to trigger a new workflow run.

### PowerShell says a log message is not a command

Text such as `Removed 1 expired consumed verification tokens` is application output from the Spring log. Do not paste it into PowerShell. Only commands shown inside a PowerShell code block should be executed.

### The `target` folder returns after deletion

Maven recreates `target` every time it compiles, tests, or packages the backend. The folder belongs on the local filesystem during development and remains excluded from Git.

## License

The reusable OTP module includes an MIT license. Add a repository-root license before publishing if the entire project should use the same terms.

## Portfolio summary

This project demonstrates API design, relational modeling, transactional consistency, JWT security, passwordless authentication, one-time token consumption, distributed IP throttling, cache-aside reads, graceful cache failure, concurrency-aware cache filling, asynchronous analytics with observability, graceful shutdown, database migrations, benchmark design, responsive frontend development, CI automation, containerization, and a completed multi-provider deployment.
