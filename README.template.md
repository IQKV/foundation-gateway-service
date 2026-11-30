> ## 🤔 What is this service all about?
>
> - Reactive API gateway — the single entry point for the iQ Key Value microservices platform.
> - Terminates client traffic, validates JWT, sanitizes headers, propagates user/tenant/plan context, and enforces platform-mode consistency before routing to downstream services.
> - Make the project easy to maintain with **8 issue templates**.
> - Quick-start documentation
> - Manage issues with **20 issue labels**.
> - Make _community healthier_ with all the guides like code of conduct, contributing, support, security...

---

# 🌐 iQ Key Value Gateway Service

Reactive API gateway providing JWT authentication, header sanitization, user/tenant context propagation, plan-feature enforcement, and observability across the iQ Key Value microservices platform.

## About

This is the front door to the iQ Key Value microservices ecosystem. Built on Spring Cloud Gateway with WebFlux, it owns all cross-cutting concerns so downstream services receive a clean, enriched, trustworthy request context. For detailed documentation, see the [docs](./docs) directory.

- **Authentication enforcement** — validates RS256 JWTs issued by the IAM service through Spring Security OAuth2 Resource Server (JWKS); paths listed in `iqkv.gateway.public-paths` bypass auth
- **Identity & plan propagation** — extracts the `user_id`, `email`, `authorities`, `tenant_id`, and `plan_code` claims from the validated JWT and forwards them as trusted downstream headers
- **Header sanitization** — strips all spoofable context headers (`X-User-*`, `X-Tenant-ID`, `X-Plan-Code`, `X-Organization-ID`, `X-Audit-*`) from every inbound request before JWT processing
- **Audit context** — captures the client IP (honouring `X-Forwarded-For`) and User-Agent and forwards them as `X-Audit-*` headers
- **Platform mode consistency** — `PlatformModeGuardFilter` queries IAM's `/actuator/info` on startup and every 60 s; on a `ROLLOUT_MODE` mismatch it sets readiness to `REFUSING_TRAFFIC` and blocks all traffic with `503`
- **Single-tenant auto-injection** — in `SINGLE_TENANT` mode, injects `X-Tenant-ID` from `iqkv.tenancy.default-tenant-key` when no tenant context is present
- **Plan-feature enforcement** — `PlanFeatureGuard` and the route-level `RequiresPlanFeatureFilterFactory` gate endpoints on plan entitlements cached from the billing service
- **Correlation tracking** — generates or propagates `X-Correlation-ID` on every request and echoes it back on the response
- **Response hardening** — adds `X-Content-Type-Options`, `X-Frame-Options`, `X-XSS-Protection`, and `Referrer-Policy` to every response
- **Aggregated Swagger UI** — SpringDoc proxies downstream `/api-docs` specs (IAM, Billing, Audit, CMS, AI Chat) into a single UI at `/swagger-ui.html`
- **Observability** — Micrometer/Prometheus metrics tagged by `route_id`, `tenant_id`, `method`, `status`; RFC 9457 problem responses; structured JSON logging with MDC context

## Quick Links

- [API Documentation](./docs/api/README.md)
- [Architecture Overview](./docs/architecture/README.md)
- [Deployment Guide](./docs/deployment/README.md)
- [Contributing Guidelines](.github/CONTRIBUTING.md)

## Filter Chain

Filters implement `GlobalFilter` + `Ordered`. Lower order values run first on the request path and last on the response path.

| Order     | Filter                         | Responsibility                                                                 |
| --------- | ------------------------------ | ------------------------------------------------------------------------------ |
| `HIGHEST` | `PlatformModeGuardFilter`      | Block all traffic with `503` when the rollout mode mismatches IAM              |
| `MIN+1`   | `ResponseTransformationFilter` | Security response headers; echo `X-Correlation-ID` (via `beforeCommit` hook)   |
| `-201`    | `MonitoringFilter`             | Record request duration and count metrics                                      |
| `-200`    | `CorrelationIdFilter`          | Generate or propagate `X-Correlation-ID`; store it in exchange attributes      |
| `-190`    | `HeaderSanitizationFilter`     | Strip spoofable context headers (`X-User-*`, `X-Tenant-ID`, `X-Audit-*`, etc.) |
| `-180`    | `AuditContextFilter`           | Extract client IP and User-Agent for audit context propagation                 |
| `-100`    | `JwtContextPropagationFilter`  | Extract JWT claims; set downstream headers                                     |
| `-50`     | `TenantContextFilter`          | In `SINGLE_TENANT` mode, inject `X-Tenant-ID` when absent                      |

Spring Security OAuth2 Resource Server validates the JWT signature (RS256 via JWKS) before the `JwtContextPropagationFilter` runs. `GlobalExceptionHandler` (`WebExceptionHandler`, order `-2`) maps exceptions to RFC 9457 problem responses.

## Downstream Headers

After the filter chain, downstream services receive the following headers on every request:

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

**Security note:** `HeaderSanitizationFilter` strips all of these headers from the incoming client request before JWT processing — only the gateway sets them after successful validation. The always-stripped set is `X-User-ID`, `X-Username`, `X-User-Email`, `X-User-Authorities`, `X-User-Permissions`, `X-Organization-ID`, `X-Plan-Code`, `X-Audit-IP`, `X-Audit-UA`, `X-Audit-Source`, and `X-Tenant-ID`. `X-Tenant-ID` is preserved only on `/api/v1/iam/auth/signin`, `/api/v1/iam/auth/refresh`, and `/api/v1/iam/ws*` paths, where the header is the only way to supply tenant context on unauthenticated requests.

## Consuming Gateway Context

Downstream services can read the enriched headers directly from the request:

```java
@GetMapping("/protected")
public ResponseEntity<?> protectedEndpoint(
    @RequestHeader("X-User-ID") String userId,
    @RequestHeader("X-User-Email") String email,
    @RequestHeader("X-User-Authorities") String authorities,
    @RequestHeader("X-Tenant-ID") String tenantId,
    @RequestHeader(value = "X-Plan-Code", required = false) String planCode,
    @RequestHeader("X-Correlation-ID") String correlationId
) {
    List<String> authorityList = Arrays.asList(authorities.split(","));
    // ...
}
```

Services that validate JWTs independently can point to the same JWKS endpoint:

```yaml
spring:
    security:
        oauth2:
            resourceserver:
                jwt:
                    jwk-set-uri: http://foundation-iam-service:8081/.well-known/jwks.json
```

## Routes

Routes are defined in `application.yml` under `spring.cloud.gateway.server.webflux.routes`:

| Route ID           | Upstream              | Predicate                          | Auth            | Notes                                                  |
| ------------------ | --------------------- | ---------------------------------- | --------------- | ------------------------------------------------------ |
| `iam-api-docs`     | `IAM_SERVICE_URI`     | `Path=/api/v1/iam/api-docs`        | Public          | `RewritePath` → `/api-docs`                            |
| `iam-jwks`         | `IAM_SERVICE_URI`     | `Path=/.well-known/**`             | Public          | JWKS for JWT validation                                |
| `iam-api`          | `IAM_SERVICE_URI`     | `Path=/api/v1/iam/**`              | Public          | All IAM endpoints (public-paths)                       |
| `billing-api-docs` | `BILLING_SERVICE_URI` | `Path=/api/v1/billing/api-docs`    | Public          | `RewritePath` → `/api-docs`                            |
| `billing-webhooks` | `BILLING_SERVICE_URI` | `Path=/api/v1/billing/webhooks/**` | Public          | Secured by Stripe signature verification               |
| `billing-api`      | `BILLING_SERVICE_URI` | `Path=/api/v1/billing/**`          | Protected (JWT) | Internal plan endpoints are public                     |
| `audit-api-docs`   | `AUDIT_SERVICE_URI`   | `Path=/api/v1/audit/api-docs`      | Public          | `RewritePath` → `/api-docs`                            |
| `audit-api`        | `AUDIT_SERVICE_URI`   | `Path=/api/v1/audit/**`            | Protected (JWT) | `PLATFORM_ADMIN` enforced downstream                   |
| `cms-api-docs`     | `CMS_SERVICE_URI`     | `Path=/api/v1/cms/api-docs`        | Public          | `RewritePath` → `/api-docs`                            |
| `cms-api`          | `CMS_SERVICE_URI`     | `Path=/api/v1/cms/**`              | Mixed           | `/api/v1/cms/pages/**` public; rest downstream auth    |
| `aichat-api-docs`  | `AI_CHAT_SERVICE_URI` | `Path=/api/v1/aichat/api-docs`     | Public          | `RewritePath` → `/api-docs`                            |
| `aichat-api`       | `AI_CHAT_SERVICE_URI` | `Path=/api/v1/aichat/**`           | Mixed           | `/api/v1/aichat/ping` public; `180 s` response timeout |

### Public paths (no JWT required)

Configured via `iqkv.gateway.public-paths` and enforced by `SecurityConfig`:

```
/api/v1/iam/**                        # All IAM endpoints
/.well-known/**                       # JWKS endpoint
/actuator/**                          # Health, info, metrics, prometheus
/api-docs/**, /swagger-ui/**, /webjars/**
/api/v1/billing/webhooks/**           # Stripe webhook receiver
/api/v1/billing/api-docs
/api/v1/billing/internal/plans
/api/v1/billing/internal/plans/public
/api/v1/audit/api-docs
/api/v1/cms/api-docs
/api/v1/cms/pages/**                  # Public CMS pages
/api/v1/aichat/api-docs
/api/v1/aichat/ping
```

> All other exchanges require authentication. `OPTIONS /**` (CORS preflight) is always permitted. Update `iqkv.gateway.public-paths` in `application.yml` to tighten or expand the public surface as the platform matures.

## Plan Feature Enforcement

The gateway caches plan entitlements so it can gate routes without a per-request remote call:

- `PlanResolver` fetches `GET /api/v1/billing/internal/plans` at startup and refreshes on `iqkv.billing.plan-refresh-interval` (default `PT10M`), keeping the latest map when billing is unreachable.
- `RequiresPlanFeatureFilterFactory` is a route filter (`RequiresPlanFeature=<feature_code>`) that reads the `X-Plan-Code` header and rejects the request with `402 Payment Required` if the feature is absent.
- `PlanFeatureGuard` is the programmatic gate (`require(planCode, featureCode)`) used by other components; it throws `PlanFeatureNotAvailableException` (`403`, body carries `featureCode`).

## Prerequisites

- Java 25 (Eclipse Temurin)
- Maven 3.9+ (wrapper `./mvnw` included)
- Node.js >= 22.15.0 & pnpm >= 10.33.2 (git hooks, commit linting)
- Docker & Docker Compose

## Quick Start

```bash
# Clone the repository
git clone https://github.com/IQKV/foundation-gateway-service.git
cd foundation-gateway-service

# Install git hooks
pnpm install

# Copy environment template and edit as needed
cp .env.example .env.local

# Start local dev infrastructure (Postgres, RabbitMQ, MailHog, Prometheus, Grafana)
docker compose up -d

# Run the application (requires IAM on :8082 and Billing on :8084 locally)
./mvnw spring-boot:run -Dspring-boot.run.profiles=local -P local
# → Gateway API:  http://localhost:8080
# → Actuator:     http://localhost:8081/actuator/health
# → Swagger UI:   http://localhost:8080/swagger-ui.html
```

## Environment Variables

| Variable                        | Default                                       | Description                                                           |
| ------------------------------- | --------------------------------------------- | --------------------------------------------------------------------- |
| `SPRING_PROFILES_ACTIVE`        | `local`                                       | Active Spring profile (`local` or `prd`)                              |
| `SERVER_PORT`                   | `8080`                                        | Gateway API port                                                      |
| `MANAGEMENT_PORT`               | `8081`                                        | Actuator / management port                                            |
| `ROLLOUT_MODE`                  | `MULTI_TENANT`                                | `iqkv.platform.rollout-mode`: `MULTI_TENANT` or `SINGLE_TENANT`       |
| `IAM_SERVICE_URI`               | `http://localhost:8080`                       | IAM route URI                                                         |
| `IAM_JWKS_URI`                  | `http://localhost:8080/.well-known/jwks.json` | JWK Set URI for JWT validation                                        |
| `IQKV_IAM_SERVICE_URL`          | `http://localhost:8081`                       | IAM base URL for `PlatformModeGuardFilter` (queries `/actuator/info`) |
| `BILLING_SERVICE_URI`           | `http://localhost:8081`                       | Billing route URI and `PlanResolver` base URL                         |
| `BILLING_PLAN_REFRESH_INTERVAL` | `PT10M`                                       | Plan cache refresh interval (ISO-8601 duration)                       |
| `AUDIT_SERVICE_URI`             | `http://localhost:8086`                       | Audit service route URI                                               |
| `CMS_SERVICE_URI`               | `http://localhost:8085`                       | CMS service route URI                                                 |
| `AI_CHAT_SERVICE_URI`           | `http://localhost:8087`                       | AI Chat service route URI                                             |
| `CORS_ALLOWED_ORIGINS`          | `*`                                           | Allowed CORS origin patterns                                          |
| `DEFAULT_TENANT_KEY`            | _(empty)_                                     | Default tenant key injected in `SINGLE_TENANT` mode                   |
| `IQKV_AUDIT_SOURCE`             | `web-gateway`                                 | Gateway identifier for audit logging                                  |

> The `local` profile (`application-local.yml`) points IAM at `:8082`/`:8083` and Billing at `:8084` so the platform services can run side by side with the gateway on `:8080`. Copy `.env.example` to `.env.local` / `.env.uat` / `.env.prd` and fill in values per environment.

## Maven Commands

```bash
# Build and test (Checkstyle and JaCoCo are skipped by default via pom properties)
./mvnw clean verify

# Run tests only
./mvnw test

# Explicit Checkstyle check
./mvnw checkstyle:check -Dcheckstyle.skip=false

# Coverage report → target/site/jacoco/index.html
./mvnw test jacoco:report -Djacoco.skip=false

# Production build
./mvnw clean package -P production
```

> `pom.xml` sets `checkstyle.skip=true` and `jacoco.skip=true` by default; JaCoCo is configured with an 80% instruction/line/branch rule but only runs when explicitly enabled.

## Docker

```bash
# Build image
docker build -t iqkv/foundation-gateway-service:latest .

# Run full platform stack (gateway + IAM + Billing + infra)
docker compose -f compose.container.yaml up -d
```

The Dockerfile uses a multi-stage build: Maven compiles in `eclipse-temurin:25-jdk-alpine`, then layers are extracted via `jarmode=tools`; the runtime stage uses `eclipse-temurin:25-jre-alpine` with a non-root `appuser` (UID 1001) and a readiness healthcheck on port 8081.

## Monitoring

| Endpoint                         | Description                                                       |
| -------------------------------- | ----------------------------------------------------------------- |
| `GET /actuator/health`           | Liveness + readiness probes (`REFUSING_TRAFFIC` on mode mismatch) |
| `GET /actuator/health/liveness`  | Kubernetes liveness probe                                         |
| `GET /actuator/health/readiness` | Kubernetes readiness probe                                        |
| `GET /actuator/metrics`          | Application metrics                                               |
| `GET /actuator/prometheus`       | Prometheus scrape endpoint                                        |
| `GET /swagger-ui.html`           | Aggregated API docs (IAM, Billing, Audit, CMS, AI Chat, Gateway)  |
| `GET /api-docs`                  | Gateway OpenAPI spec                                              |

Custom metrics (`GatewayMetrics`): `gateway.requests.total`, `gateway.requests.duration`, `gateway.security.auth.failures.total`, `gateway.rate_limit.hits.total`, `gateway.downstream.errors.total`. Grafana dashboards (`docker/grafana/`) use Prometheus as the data source.

## Project Structure

```
src/main/java/com/iqkv/foundation/gatewayservice/
├── GatewayServiceApplication.java               # @SpringBootApplication, @EnableScheduling
├── infrastructure/
│   ├── config/
│   │   ├── GatewayProperties.java               # @ConfigurationProperties(iqkv.gateway) — public-paths, audit-source
│   │   ├── GatewayConfigurationProperties.java  # iqkv.tenancy / iqkv.iam / iqkv.billing (Tenancy, Iam, Billing)
│   │   ├── PlatformConfigurationProperties.java # iqkv.platform.rollout-mode
│   │   ├── RolloutMode.java                     # MULTI_TENANT | SINGLE_TENANT
│   │   ├── SecurityConfig.java                  # WebFlux security, JWT converter, public-path matcher
│   │   ├── PlatformModeGuardFilter.java         # Startup + 60 s rollout-mode consistency check (HIGHEST)
│   │   ├── PlatformModeValidator[Impl].java     # Startup rollout-mode validation (ApplicationRunner)
│   │   ├── JacksonJsonMapperConfig.java         # Jackson 3 JsonMapper bean
│   │   └── WebClientConfig.java                 # WebClient.Builder bean
│   ├── monitoring/
│   │   ├── GatewayMetrics.java                  # Micrometer counters/timers
│   │   └── MonitoringFilter.java                # Request metrics (order -201)
│   └── security/
│       ├── CorrelationIdFilter.java             # Generate/propagate X-Correlation-ID (order -200)
│       ├── HeaderSanitizationFilter.java        # Strip spoofable headers (order -190)
│       ├── AuditContextFilter.java              # Extract IP/UA for audit context (order -180)
│       ├── JwtContextPropagationFilter.java     # Enrich downstream headers from JWT (order -100)
│       ├── JwtClaimNames.java                   # Claim name constants read by this service
│       ├── TenantContextFilter.java             # X-Tenant-ID resolution / single-tenant injection (order -50)
│       ├── TenantContextResolutionPolicy.java   # Mode-aware tenant resolution policy
│       └── ResponseTransformationFilter.java    # Security headers + correlation echo (order MIN+1)
├── plan/
│   ├── PlanResolver.java                        # Cached plan entitlements from billing
│   ├── PlanEntitlement.java / PlanFeature.java  # Local plan model (no billing dependency)
│   ├── PlanFeatureGuard.java                    # require()/hasFeature() entitlement gate
│   └── RequiresPlanFeatureFilterFactory.java    # Route filter → 402 Payment Required
└── shared/exception/
    ├── GlobalExceptionHandler.java              # RFC 9457 problem responses (order -2)
    ├── GatewayServiceException.java             # Abstract base
    └── DownstreamServiceException, RouteNotFoundException, JwtClaimExtractionException,
        RateLimitExceededException, InvalidPlatformModeException, PlanFeatureNotAvailableException
```

## License

This project is licensed under the Apache License. See the [LICENSE](LICENSE) file for details.

## Contributing

Please read our [Contributing Guidelines](.github/CONTRIBUTING.md) and [Code of Conduct](.github/CODE_OF_CONDUCT.md).

---

## 🧩 Boilerplate Architecture

- **Rendering model**: Reactive — Spring Cloud Gateway + WebFlux, non-blocking I/O end-to-end
- **Security**: Spring Security OAuth2 Resource Server; JWT RS256 validated via JWKS URI (IAM service); public path list in `GatewayProperties`; all context headers stripped from inbound requests before JWT processing
- **Filter chain**: Eight ordered `GlobalFilter` beans — platform mode guard → request metrics → correlation ID → header sanitization → audit context → JWT propagation → tenant context resolution → response hardening
- **Platform rollout mode**: Controlled via `ROLLOUT_MODE` (`MULTI_TENANT` | `SINGLE_TENANT`); must be identical across IAM, Billing, and Gateway; `PlatformModeGuardFilter` queries IAM `/actuator/info` on startup and every 60 s, comparing `platform.rollout-mode`; readiness set to `REFUSING_TRAFFIC` on mismatch; fail-open on transient IAM unavailability
- **Single-tenant mode**: `TenantContextFilter` auto-injects `X-Tenant-ID` from `DEFAULT_TENANT_KEY` when no tenant context is present (covers unauthenticated sign-in and pre-auth requests); multi-tenant mode preserves existing tenant-selection flow from JWT
- **Plan-feature enforcement**: `PlanResolver` caches entitlements from billing; `RequiresPlanFeatureFilterFactory` gates routes with `402`; `PlanFeatureGuard` provides the programmatic gate
- **Aggregated Swagger UI**: springdoc-openapi webflux variant; proxies `/api-docs` from IAM, Billing, Audit, CMS, and AI Chat into a single UI at `/swagger-ui.html`
- **Observability**: Micrometer + Prometheus; structured JSON logging with MDC; health probes for Kubernetes readiness/liveness
- **GitHub Integration**: Issue templates, labels, Dependabot, and CI workflows
- **Quality Tools**: Checkstyle, JaCoCo (80% gate), ArchUnit, commit convention enforcement

> See [AGENTS.md](AGENTS.md) for repository structure, code patterns, and agent guidelines.
