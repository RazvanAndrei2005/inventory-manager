# 📦 Inventory Manager — Full-Stack Inventory & Order Platform

[![CI](https://github.com/RazvanAndrei2005/inventory-manager/actions/workflows/ci.yml/badge.svg)](https://github.com/RazvanAndrei2005/inventory-manager/actions/workflows/ci.yml)
![Status](https://img.shields.io/badge/Status-Live%20Production-10b981?style=flat-square)
![Java](https://img.shields.io/badge/Java-25-ed8b00?style=flat-square&logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.1-6db33f?style=flat-square&logo=springboot&logoColor=white)
![Next.js](https://img.shields.io/badge/Next.js-16.4-000000?style=flat-square&logo=nextdotjs&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169e1?style=flat-square&logo=postgresql&logoColor=white)
![Playwright](https://img.shields.io/badge/Playwright-E2E%20Tested-2ead33?style=flat-square&logo=playwright&logoColor=white)
![License](https://img.shields.io/badge/License-MIT-blue?style=flat-square)

A full-stack inventory, order fulfillment, and operations platform built with **Spring Boot 4 (Java 25)**, **Next.js 16 (React 19, TypeScript, Tailwind CSS)**, and **PostgreSQL 16 (Flyway)**.

Designed with production-grade security and data integrity: **rotating SHA-256 refresh tokens with reuse detection**, **in-memory JWT access tokens with immediate logout revocation**, **role-based access control (`ADMIN`, `MANAGER`, `USER`)**, **`@Version` optimistic locking**, **event-driven `AFTER_COMMIT` low-stock webhook alerts**, **pluggable S3/Cloudflare R2 + PostgreSQL product image uploads**, **stock & admin audit trails**, **interactive analytics charts**, **RFC-4180 CSV & OpenPDF invoice/packing-slip exports**, **Testcontainers + Playwright E2E suites**, and **`X-Request-Id` MDC observability**.

---

## 🌐 Live Deployment

| Service | Platform | Live URL |
| --- | --- | --- |
| **Web Application (Frontend)** | Vercel (Next.js 16) | [https://inventorymanager-livid.vercel.app](https://inventorymanager-livid.vercel.app) |
| **REST API (Backend)** | Render (Docker, JRE 25) | [https://inventory-manager-cyfw.onrender.com](https://inventory-manager-cyfw.onrender.com) |
| **Liveness Probe** | Spring Boot / Actuator | [`GET /api/health`](https://inventory-manager-cyfw.onrender.com/api/health) · [`GET /actuator/health`](https://inventory-manager-cyfw.onrender.com/actuator/health) |
| **Database** | Neon Serverless PostgreSQL 16 | Pooled JDBC runtime + Unpooled Flyway (`V1`–`V9`) |

> **Uptime Note:** A scheduled keep-alive check pings `/api/health` every 10 minutes to keep the Render container warm. After a fresh deployment or container restart, startup may still take **30–60 seconds** while the JVM and Flyway initialize.

---

## 🏛️ System Architecture

### Cloud & Layered Architecture

```mermaid
flowchart LR
    subgraph ClientLayer["Client & Edge (Vercel)"]
        Browser["Browser (React 19 + Tailwind CSS)"]
        NextApp["Next.js 16 App Router"]
        Browser <--> NextApp
    end

    subgraph BackendLayer["Spring Boot 4 API (Render Docker, Java 25)"]
        ReqId["RequestIdFilter (X-Request-Id + MDC)"]
        RateLim["AuthRateLimitFilter (Bounded IP Buckets)"]
        JwtFilt["JwtAuthenticationFilter + Revocation Check"]
        Ctrl["REST Controllers (@PreAuthorize)"]
        Svc["Transactional Services + OpenPDF / CSV"]
        Repo["Spring Data JPA (@EntityGraph + @Lock)"]

        ReqId --> RateLim --> JwtFilt --> Ctrl --> Svc --> Repo
    end

    subgraph DataLayer["Data & Schema (Neon)"]
        NeonPool[("Neon PostgreSQL 16 (Pooled JDBC)")]
        Flyway["Flyway Migrations (V1-V9 Unpooled)"]
    end

    Browser -->|"HTTPS + Bearer JWT"| ReqId
    Repo -->|"Optimistic & Pessimistic Locks"| NeonPool
    Flyway -->|"Schema Validation"| NeonPool
```

### Authentication Rotation & Order Stock Lifecycle

```mermaid
sequenceDiagram
    actor User
    participant UI as Next.js Client (Memory JWT)
    participant API as Spring Boot 4 API
    participant DB as PostgreSQL 16

    User->>UI: Sign In (username, password)
    UI->>API: POST /api/auth/login
    API->>DB: Verify BCrypt + store SHA-256 refresh hash
    API-->>UI: 200 OK (15m accessToken + 7d refreshToken + X-Request-Id)

    User->>UI: Place Order (items)
    UI->>API: POST /api/orders (Bearer accessToken)
    API->>DB: Lock/check stock (@Version), deduct qty, lock unitPrice, log SALE movement
    API-->>UI: 201 Created (Order PENDING)

    Note over UI,API: Access token expires after 15m
    UI->>API: POST /api/auth/refresh (refreshToken)
    API->>DB: SELECT ... FOR UPDATE (rotate token or revoke all on reuse)
    API-->>UI: 200 OK (New accessToken + rotated refreshToken)
```

---

## 🖥️ Application Preview

### Interactive Analytics Dashboard (`/`)
Live store-wide or personal KPIs, interactive `7D` / `14D` / `30D` daily revenue & order volume chart, workflow status donut breakdown, top-selling product leaderboard, and low-stock alerts.

![Interactive Analytics Dashboard](docs/dashboard.png)

### Order Workflow, CSV Exports & PDF Invoices (`/orders`)
Purchase-time price locking, status progression (`PENDING` → `CONFIRMED` → `SHIPPED` → `DELIVERED`), stock-restoring cancellations, filtered CSV reports, and per-order OpenPDF invoices & packing slips.

![Orders & PDF Invoices](docs/orders.png)

### User Administration & Immutable Audit Trail (`/admin/users`)
Role management, instant account disablement (revoking active refresh tokens), self-modification guards, and an auditable history of `ROLE_CHANGED` and `STATUS_CHANGED` events with actor IDs and timestamps.

![User Management & Admin Audit Log](docs/admin-audit-log.png)

### OpenAPI 3 / Swagger UI (`/swagger-ui.html`)

![Swagger UI](docs/swagger-ui.png)

---

## 🛠️ Tech Stack

| Layer | Technologies |
| --- | --- |
| **Backend** | Java 25, Spring Boot 4.1.1, Spring Security, Spring Data JPA / Hibernate, Bean Validation, Spring Boot Actuator, AWS SDK v2 S3, OpenPDF 2.0.3, JJWT 0.12.6, SpringDoc OpenAPI 3 |
| **Database** | PostgreSQL 16 (Neon in production, Docker Compose locally), Flyway (`V1`–`V9`), `ddl-auto=validate` |
| **Frontend** | Next.js 16.4 (App Router, Turbopack), React 19, TypeScript 5, Tailwind CSS 4, Lucide Icons |
| **Testing** | JUnit 5, Mockito, AssertJ, MockMvc, Testcontainers (PostgreSQL 16), Playwright (Chromium E2E), ESLint |
| **DevOps & CI** | Multi-stage Alpine JRE 25 `Dockerfile` (non-root user, `MaxRAMPercentage=75%`), GitHub Actions CI (Backend + Frontend/E2E) |

---

## ✨ Key Engineering Highlights

* **Hardened JWT & Refresh Rotation**:
  * **15-minute** stateless access tokens (`jti` UUID claims) kept strictly **in JavaScript memory** on the frontend (never written to `localStorage`) with `BroadcastChannel` tab synchronization and automatic `/login` redirect on session expiry.
  * **7-day** single-use refresh tokens stored as **SHA-256 hashes** in PostgreSQL, rotated under **`PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`)** locks with automatic token-family revocation on reuse detection.
  * **Immediate Logout Revocation**: `POST /api/auth/logout` revokes both the refresh token in PostgreSQL and the active bearer access token via `RevokedAccessTokenService` (backed by an in-memory cache + durable `revoked_access_tokens` table).
* **Concurrency & Data Integrity**:
  * `@Version` optimistic locking on `Product` prevents lost stock updates under concurrent orders (`409 Conflict`).
  * Orders sort line items deterministically by `productId` to prevent deadlocks, lock `unitPrice` at purchase time, record `SALE` movements, and restore stock (`ADJUSTMENT`) upon cancellation.
* **Security & Abuse Resistance**:
  * Bounded, atomic per-IP sliding window rate limiter (`AuthRateLimitFilter`) with oldest-window eviction under saturation on `/api/auth/*`.
  * Explicit HTTP security headers (`X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy`, `Permissions-Policy`) enforced on both Spring Boot API and Next.js edge responses.
  * Escaped SQL `LIKE` wildcards (`%`, `_`, `\`) in dynamic JPA Specifications, BCrypt 72-char password bounds, and OWASP spreadsheet formula-injection neutralization (`=`, `+`, `-`, `@`, `\t`, `\r`) in CSV exports.
* **Event-Driven Low-Stock Alerts, Emails & Webhooks**:
  * Stock deductions crossing the configured threshold publish `LowStockDetectedEvent`, handled asynchronously (`@Async` + `@TransactionalEventListener(phase = AFTER_COMMIT)`) so rolled-back orders never trigger phantom alerts.
  * Sends HTML-escaped + plain-text emails to enabled account login emails (`All Enabled Accounts` or `Staff Only`) using **Brevo HTTPS API** (`messageVersions` per-recipient envelopes — works with any verified sender address without a custom domain), **Resend HTTPS API**, or **SMTP**, while masking webhook tokens in API responses and sanitizing upstream error logs.
* **Pluggable Product Media Storage**:
  * Supports **S3-compatible object storage** (Cloudflare R2, AWS S3, MinIO) via AWS SDK v2 with an automatic **zero-config PostgreSQL fallback** (`product_images` binary table isolated from `products` queries) when S3 credentials are omitted.
  * Enforces **magic-byte signature inspection** (`PNG`, `JPEG`, `WebP`, `GIF` — rejecting `SVG` XSS payloads), **header-level dimension bomb protection** (`≤ 4096×4096`), automatic proportional downscaling (`≤ 800px`), and immutable `ETag` / `304 Not Modified` HTTP caching.
* **Reports, Documents & Analytics**:
  * Bounded paginated batch CSV exports (`products.csv`, `stock-movements.csv`, `orders.csv`) and locale-safe OpenPDF documents (`order-{id}-invoice.pdf`, `order-{id}-packing-slip.pdf`).
  * Pure SQL aggregate analytics (`GET /api/analytics/summary`) with role-isolated scopes (`store` for `ADMIN` / `MANAGER`, `my` for `USER`).
* **Observability & Traceability**:
  * `RequestIdFilter` assigns or validates `X-Request-Id`, binds it to SLF4J `MDC` (`[%X{requestId:-}]` in logs), and exposes it over CORS.
  * Spring Boot Actuator exposes `/actuator/health` publicly for container probes while restricting `/actuator/metrics` and `/actuator/info` to `ROLE_ADMIN`.

---

## 🏗️ Project Structure

```text
inventory-manager/
├── src/main/java/com/inventory/manager/
│   ├── config/          # CorsConfig, DataSeeder, OpenApiConfig, RequestIdFilter, StorageProperties, Neon processor
│   ├── controller/      # Auth, User, Admin, AdminAuditLog, Analytics, Alerts, Category, Product, ProductImage, Order, StockMovement, Health
│   ├── dto/             # Validated request & response DTOs
│   ├── entity/          # JPA entities & enums (User, Product, ProductImage, Category, Order, StockMovement, RefreshToken, RevokedAccessToken, AdminAuditLog, LowStockAlert)
│   ├── event/           # Spring application events (LowStockDetectedEvent)
│   ├── exception/       # GlobalExceptionHandler & unified ErrorResponseDto
│   ├── repository/      # Spring Data JPA repositories (@EntityGraph, @Lock, aggregate JPQL)
│   ├── security/        # SecurityConfig, JwtTokenProvider, JwtAuthenticationFilter, AuthRateLimitFilter, RevokedAccessTokenService
│   ├── service/         # Transactional business logic, LowStockAlertService/Listener, ProductImageService/Storage & OrderPdfService
│   ├── specification/   # Dynamic JPA Specifications (Product, StockMovement, AdminAuditLog)
│   └── util/            # CsvExportUtil, ExportResponseUtil, ImageValidationUtil
├── src/main/resources/db/migration/
│   └── V1..V9__*.sql    # Flyway schema migrations (users, products, stock_movements, orders, refresh_tokens, admin_audit_logs, revoked_access_tokens, product_images, low_stock_alerts)
├── src/test/java/       # 103 unit tests + Testcontainers PostgreSQL integration suites
└── frontend/
    ├── src/app/         # Next.js 16 routes (/, /login, /register, /products, /categories, /orders, /stock-movements, /alerts, /admin/users)
    ├── src/components/  # AppShell role-aware navigation & ProductThumbnail components
    ├── src/context/     # AuthContext session & cross-tab management
    ├── src/lib/         # Fetch client with memory JWT, auto-refresh, FormData uploads, and Blob file downloader
    └── e2e/             # 7 Playwright Chromium E2E tests & stateful API fixture
```

---

## 🚀 Getting Started Locally

### Prerequisites

* **JDK 25** & **Maven 3.9+** (or `./mvnw` wrapper)
* **Node.js 22+** & **npm**
* **Docker & Docker Compose** (for local PostgreSQL 16 and Testcontainers)

### 1. Environment Variables

Copy `.env.example` to `.env` (gitignored). Required secrets intentionally have no defaults so startup fails fast if misconfigured:

| Variable | Description | Example / Default |
| --- | --- | --- |
| `DB_URL` | PostgreSQL JDBC URL | `jdbc:postgresql://localhost:5432/inventory_db` |
| `DB_USERNAME` | PostgreSQL user | `inventory_user` |
| `DB_PASSWORD` | PostgreSQL password | `change-me` |
| `JWT_SECRET` | Base64 secret key (≥ 32 bytes) | `openssl rand -base64 32` |
| `ADMIN_USERNAME` / `ADMIN_EMAIL` / `ADMIN_PASSWORD` | Seeded `ROLE_ADMIN` account | `admin` / `admin@example.com` / `change-me` |
| `MANAGER_USERNAME` / `MANAGER_EMAIL` / `MANAGER_PASSWORD` | Seeded `ROLE_MANAGER` account | `manager` / `manager@example.com` / `change-me` |
| `CORS_ALLOWED_ORIGINS` | Allowed frontend origins | `http://localhost:3000` |
| `JWT_EXPIRATION_MS` | *(Optional)* Access token TTL | `900000` (15m) |
| `JWT_REFRESH_EXPIRATION_MS` | *(Optional)* Refresh token TTL | `604800000` (7d) |
| `STORAGE_MODE` | *(Optional)* Image backend (`auto`, `s3`, `database`) | `auto` |
| `S3_BUCKET` / `S3_ACCESS_KEY` / `S3_SECRET_KEY` | *(Optional)* S3 / Cloudflare R2 / MinIO credentials | Omit for automatic PostgreSQL fallback |
| `S3_ENDPOINT` / `S3_REGION` / `S3_PUBLIC_BASE_URL` | *(Optional)* Custom S3 endpoint, region & CDN base URL | `auto` |
| `ALERT_WEBHOOK_URL` | *(Optional)* Default Slack / Discord / HTTP webhook URL for low-stock alerts | Masked in `/alerts` UI |
| `BREVO_API_KEY` / `MAIL_FROM` | *(Optional)* Brevo HTTPS API key & verified sender address (no custom domain required) | Recommended on Render |
| `RESEND_API_KEY` | *(Optional)* Resend HTTPS API key (requires verified domain to email external users) | Fallback if `BREVO_API_KEY` unset |
| `SMTP_HOST` / `SMTP_PORT` / `SMTP_USERNAME` / `SMTP_PASSWORD` | *(Optional)* Standard SMTP credentials (fallback if HTTPS mail keys unset) | `587` (STARTTLS) |

### 2. Run Backend & Database

```bash
# Start PostgreSQL 16 container (add `--profile s3` to also start local MinIO)
docker compose up -d

# Start Spring Boot API on http://localhost:8081 (Flyway runs V1-V9 automatically)
./mvnw spring-boot:run
```

* **Swagger UI (dev profile):** `http://localhost:8081/swagger-ui.html`
* **Health Check:** `http://localhost:8081/actuator/health`

### 3. Run Frontend

```bash
cd frontend
npm install
NEXT_PUBLIC_API_URL=http://localhost:8081 npm run dev
```

Open `http://localhost:3000`.

### 4. Run Automated Tests

```bash
# Full backend unit + Testcontainers PostgreSQL integration suite
./mvnw -B verify

# Frontend ESLint, production build, and Playwright Chromium E2E suite
cd frontend
npm run lint
npm run build
npm run test:e2e
```

---

## 📑 API Endpoints Overview

### Auth (`/api/auth`) — Public (Rate-Limited)

| Method | Endpoint | Description |
| --- | --- | --- |
| `POST` | `/api/auth/register` | Register a new `ROLE_USER` account (password 6–72 chars) |
| `POST` | `/api/auth/login` | Authenticate and receive `accessToken` + `refreshToken` |
| `POST` | `/api/auth/refresh` | Rotate refresh token (revokes all user tokens on reuse) |
| `POST` | `/api/auth/logout` | Revoke refresh token and active `Bearer` access token (`204`) |

### Users & Admin (`/api/users`, `/api/admin`)

| Method | Endpoint | Access | Description |
| --- | --- | --- | --- |
| `GET` | `/api/users/me` | Authenticated | Current user profile |
| `GET` | `/api/admin/users` | `ADMIN` | Paginated user list |
| `GET` | `/api/admin/users/{id}` | `ADMIN` | User details by ID |
| `PATCH` | `/api/admin/users/{id}/role` | `ADMIN` | Change role (`409` on self; logs `ROLE_CHANGED`) |
| `PATCH` | `/api/admin/users/{id}/status` | `ADMIN` | Enable/disable user (`409` on self; revokes tokens & logs `STATUS_CHANGED`) |
| `GET` | `/api/admin/audit-logs` | `ADMIN` | Filterable admin audit trail (`action`, `actorId`, `targetUserId`, `from`, `to`) |

### Categories & Products (`/api/categories`, `/api/products`)

| Method | Endpoint | Access | Description |
| --- | --- | --- | --- |
| `GET` | `/api/categories` | Authenticated | Paginated categories |
| `POST` / `PUT` | `/api/categories`, `/api/categories/{id}` | `ADMIN`, `MANAGER` | Create or update category |
| `DELETE` | `/api/categories/{id}` | `ADMIN` | Delete category (`409` if products assigned) |
| `GET` | `/api/products` | Authenticated | Filterable, sortable, paginated product catalog |
| `GET` | `/api/products/low-stock` | Authenticated | Products at or below `threshold` (default `5`) |
| `GET` | `/api/products/export` | Authenticated | Download filtered `products.csv` |
| `POST` / `PUT` | `/api/products`, `/api/products/{id}` | `ADMIN`, `MANAGER` | Create or update product (records stock movement) |
| `POST` / `DELETE` | `/api/products/{id}/image` | `ADMIN`, `MANAGER` | Upload (`multipart/form-data`, ≤ 5 MB) or remove product image |
| `GET` | `/api/products/{id}/image` | Public | Serve cached product thumbnail (`ETag` + `304 Not Modified`) |
| `PATCH` | `/api/products/{id}/restock` | `ADMIN`, `MANAGER` | Increment stock (`quantity > 0`; records `RESTOCK`) |
| `DELETE` | `/api/products/{id}` | `ADMIN` | Delete product (`409` if referenced by orders) |

### Stock Movements, Orders & Analytics

| Method | Endpoint | Access | Description |
| --- | --- | --- | --- |
| `GET` | `/api/stock-movements` | `ADMIN`, `MANAGER` | Filterable stock audit history |
| `GET` | `/api/stock-movements/export` | `ADMIN`, `MANAGER` | Download filtered `stock-movements.csv` |
| `POST` | `/api/stock-movements/adjustments` | `ADMIN`, `MANAGER` | Record manual positive/negative stock adjustment |
| `POST` | `/api/orders` | Authenticated | Place order (deducts stock, locks unit prices, logs `SALE`) |
| `GET` | `/api/orders/my` | Authenticated | Authenticated user's orders |
| `GET` | `/api/orders` | `ADMIN`, `MANAGER` | All customer orders |
| `GET` | `/api/orders/export` | Authenticated | Download `orders.csv` (`scope=my\|all`, optional `status`) |
| `GET` | `/api/orders/{id}/invoice` | Owner / Privileged | Download `order-{id}-invoice.pdf` |
| `GET` | `/api/orders/{id}/packing-slip` | Owner / Privileged | Download `order-{id}-packing-slip.pdf` |
| `PATCH` | `/api/orders/{id}/status` | `ADMIN`, `MANAGER` | Advance order workflow status |
| `POST` | `/api/orders/{id}/cancel` | Owner / Privileged | Cancel `PENDING`/`CONFIRMED` order and restore stock |
| `GET` | `/api/analytics/summary` | Authenticated | KPIs, timezone-aware daily revenue series (`days=1..90`, `tz`), status breakdown & top products |
| `GET` | `/api/alerts` | `ADMIN`, `MANAGER` | Paginated low-stock alert delivery history (`LOGGED`, `SENT`, `FAILED`) |
| `GET` / `PUT` | `/api/alerts/settings` | `ADMIN` (`GET`: `MANAGER`) | View or update alert threshold, enabled flag & webhook URL |
| `POST` | `/api/alerts/test` | `ADMIN`, `MANAGER` | Trigger a manual test webhook & log entry |

### Observability (`/api/health`, `/actuator`)

| Method | Endpoint | Access | Description |
| --- | --- | --- | --- |
| `GET` | `/api/health`, `/actuator/health` | Public | Liveness & readiness status |
| `GET` | `/actuator/metrics`, `/actuator/info` | `ADMIN` | JVM, HTTP, HikariCP, and application metrics |

Every response includes an `X-Request-Id` header matching the `[requestId]` correlation field in server logs, and errors return a consistent `ErrorResponseDto`:

```json
{
  "timestamp": "2026-12-06T19:00:00",
  "status": 404,
  "error": "Not Found",
  "message": "Product not found with id: 42",
  "path": "/api/products/42"
}
```

---

## 📄 License

This project is licensed under the [MIT License](LICENSE).
