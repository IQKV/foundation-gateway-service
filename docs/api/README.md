## 📜 API Documentation

The gateway is the single entry point for the iQ Key Value platform. It proxies requests to downstream services after JWT validation, header sanitization, and context propagation.

---

### Routes

All API versioning follows the `/api/v1/{service}/{resource}` path-based convention. Routes are defined in `application.yml` under `spring.cloud.gateway.server.webflux.routes`.

| Route ID           | Upstream Service | Predicate                          | Auth                      | Description                                                              |
| ------------------ | ---------------- | ---------------------------------- | ------------------------- | ------------------------------------------------------------------------ |
| `iam-api-docs`     | IAM service      | `Path=/api/v1/iam/api-docs`        | Public                    | Proxies IAM OpenAPI spec (`RewritePath` → `/api-docs`)                   |
| `iam-jwks`         | IAM service      | `Path=/.well-known/**`             | Public                    | JWKS endpoint for JWT validation                                         |
| `iam-api`          | IAM service      | `Path=/api/v1/iam/**`              | Public                    | All IAM API endpoints                                                    |
| `billing-api-docs` | Billing service  | `Path=/api/v1/billing/api-docs`    | Public                    | Proxies Billing OpenAPI spec (`RewritePath` → `/api-docs`)               |
| `billing-webhooks` | Billing service  | `Path=/api/v1/billing/webhooks/**` | Public (Stripe signature) | Stripe webhook ingestion                                                 |
| `billing-api`      | Billing service  | `Path=/api/v1/billing/**`          | Protected (JWT)           | All billing API endpoints; internal plan endpoints are public            |
| `audit-api-docs`   | Audit service    | `Path=/api/v1/audit/api-docs`      | Public                    | Proxies Audit OpenAPI spec (`RewritePath` → `/api-docs`)                 |
| `audit-api`        | Audit service    | `Path=/api/v1/audit/**`            | Protected (JWT)           | Audit API endpoints (`PLATFORM_ADMIN` enforced downstream)               |
| `cms-api-docs`     | CMS service      | `Path=/api/v1/cms/api-docs`        | Public                    | Proxies CMS OpenAPI spec (`RewritePath` → `/api-docs`)                   |
| `cms-api`          | CMS service      | `Path=/api/v1/cms/**`              | Mixed                     | `/api/v1/cms/pages/**` public; remaining endpoints authorized downstream |
| `aichat-api-docs`  | AI Chat service  | `Path=/api/v1/aichat/api-docs`     | Public                    | Proxies AI Chat OpenAPI spec (`RewritePath` → `/api-docs`)               |
| `aichat-api`       | AI Chat service  | `Path=/api/v1/aichat/**`           | Mixed                     | `/api/v1/aichat/ping` public; `180 s` response timeout                   |

Public paths are configured via `iqkv.gateway.public-paths` in `application.yml`.

---

### Downstream Services

| Service         | Base Path            | Default URI             |
| --------------- | -------------------- | ----------------------- |
| IAM service     | `/api/v1/iam/**`     | `http://localhost:8080` |
| Billing service | `/api/v1/billing/**` | `http://localhost:8081` |
| Audit service   | `/api/v1/audit/**`   | `http://localhost:8086` |
| CMS service     | `/api/v1/cms/**`     | `http://localhost:8085` |
| AI Chat service | `/api/v1/aichat/**`  | `http://localhost:8087` |

> Defaults reflect the standalone gateway configuration. The `local` profile (`application-local.yml`) overrides IAM to `:8082`/`:8083` and Billing to `:8084` so platform services can run alongside the gateway.

---

### Aggregated Swagger UI

The gateway aggregates OpenAPI specs from all downstream services at `/swagger-ui.html`.

| Name            | Spec URL                         |
| --------------- | -------------------------------- |
| IAM Service     | `{IAM_SERVICE_URI}/api-docs`     |
| Billing Service | `{BILLING_SERVICE_URI}/api-docs` |
| Audit Service   | `{AUDIT_SERVICE_URI}/api-docs`   |
| CMS Service     | `{CMS_SERVICE_URI}/api-docs`     |
| AI Chat Service | `{AI_CHAT_SERVICE_URI}/api-docs` |
| Gateway         | `/api-docs`                      |

---

### Downstream Headers

After JWT validation, the gateway injects the following headers on every authenticated request:

| Header               | Source                                     | Description                                             |
| -------------------- | ------------------------------------------ | ------------------------------------------------------- |
| `X-User-ID`          | JWT `user_id` claim                        | User identifier (UUID)                                  |
| `X-User-Email`       | JWT `email` claim                          | User email address                                      |
| `X-User-Authorities` | JWT `authorities` claim                    | Comma-separated authority list (e.g. `ADMIN,MEMBER`)    |
| `X-Tenant-ID`        | JWT `tenant_id` claim / default tenant key | Tenant key (8-char NanoID)                              |
| `X-Plan-Code`        | JWT `plan_code` claim                      | Active plan code (absent when there is no subscription) |
| `X-Correlation-ID`   | Generated / propagated                     | Request correlation ID for distributed tracing          |
| `X-Audit-IP`         | Client IP (`X-Forwarded-For` first hop)    | Original client IP for audit logging                    |
| `X-Audit-UA`         | Client `User-Agent`                        | Original client User-Agent for audit logging            |
| `X-Audit-Source`     | `iqkv.gateway.audit-source`                | Gateway identifier (default `web-gateway`)              |

The gateway strips all of these headers from the incoming client request before JWT processing to prevent identity spoofing. `X-Tenant-ID` is preserved only on `/api/v1/iam/auth/signin`, `/api/v1/iam/auth/refresh`, and `/api/v1/iam/ws*` paths.

---

### Interactive Documentation

Swagger UI is available at `http://localhost:8080/swagger-ui.html` when the gateway is running locally.
