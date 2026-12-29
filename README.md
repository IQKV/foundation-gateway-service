> ## What is this template all about?
>
> A production-ready starter kit that comes with the routine checks already in place — CI build, commit-message and pull-request title validation, and automated dependency updates. It lets you start from working functionality rather than wiring the basics from scratch.

---

# iQ Key Value Gateway Service

Reactive API gateway providing JWT authentication, header sanitization, user/tenant context
propagation, plan-feature enforcement, and observability across the iQ Key Value
microservices platform.

![CI](https://img.shields.io/github/actions/workflow/status/IQKV/foundation-gateway-service/build-maven-project.yml?label=CI)
![License](https://img.shields.io/github/license/IQKV/foundation-gateway-service)

## Quick Links

- [API Documentation](./docs/api/README.md)
- [Architecture Overview](./docs/architecture/README.md)
- [Deployment Guide](./docs/deployment/README.md)
- [Contributing Guidelines](.github/CONTRIBUTING.md)

---

## What this service does

This is the front door to the iQ Key Value microservices ecosystem. Built on Spring Cloud
Gateway with WebFlux, it owns all cross-cutting concerns so downstream services receive a
clean, enriched, trustworthy request context.

Every inbound request passes through an ordered filter chain: spoofable context headers are
stripped before JWT processing, the validated JWT claims are forwarded as trusted headers,
audit context (client IP, User-Agent) is captured, and security response headers are added
on the way out. Correlation IDs are generated or propagated on every request and echoed back
on the response.

Platform mode consistency is enforced continuously — the gateway queries IAM's
`/actuator/info` on startup and every 60 seconds and blocks all traffic with `503` if the
`ROLLOUT_MODE` mismatches. In `SINGLE_TENANT` mode the default tenant key is auto-injected
when no tenant context is present.

Plan-feature enforcement runs at the route level: entitlements are cached from the billing
service and routes can require a feature code, returning `402 Payment Required` when the
caller's plan does not include it.

An aggregated Swagger UI at `/swagger-ui.html` proxies the API specs from all downstream
services (IAM, Billing, Audit, CMS, AI Chat) into a single interface.

---

## Filter Chain

Filters implement `GlobalFilter` + `Ordered`. Lower order values run first on the request
path and last on the response path.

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

Spring Security OAuth2 Resource Server validates the JWT signature (RS256 via JWKS) before
`JwtContextPropagationFilter` runs. `GlobalExceptionHandler` (`WebExceptionHandler`,
order `-2`) maps exceptions to RFC 9457 problem responses.

---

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

**Security note:** `HeaderSanitizationFilter` strips all of these headers from the incoming
client request before JWT processing — only the gateway sets them after successful
validation. `X-Tenant-ID` is preserved only on `/api/v1/iam/auth/signin`,
`/api/v1/iam/auth/refresh`, and `/api/v1/iam/ws*` paths, where the header is the only way
to supply tenant context on unauthenticated requests.

---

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

---

## Routes

Routes are defined in `application.yml` under
`spring.cloud.gateway.server.webflux.routes`:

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

> All other exchanges require authentication. `OPTIONS /**` (CORS preflight) is always
> permitted. Update `iqkv.gateway.public-paths` in `application.yml` to tighten or expand
> the public surface as the platform matures.

---

## Plan Feature Enforcement

The gateway caches plan entitlements so it can gate routes without a per-request remote call:

- `PlanResolver` fetches `GET /api/v1/billing/internal/plans` at startup and refreshes on
  `iqkv.billing.plan-refresh-interval` (default `PT10M`), keeping the latest map when
  billing is unreachable.
- `RequiresPlanFeatureFilterFactory` is a route filter (`RequiresPlanFeature=<feature_code>`)
  that reads the `X-Plan-Code` header and rejects the request with `402 Payment Required`
  if the feature is absent.
- `PlanFeatureGuard` is the programmatic gate (`require(planCode, featureCode)`) used by
  other components; it throws `PlanFeatureNotAvailableException` (`403`, body carries
  `featureCode`).

---

## Prerequisites

- Java 25 (Eclipse Temurin)
- Maven 3.9+ (wrapper `./mvnw` included)
- Node.js >= 22.15.0 & pnpm >= 10.33.2 (git hooks, commit linting)
- Docker & Docker Compose

## Quick Start

```bash
git clone https://github.com/IQKV/foundation-gateway-service.git
cd foundation-gateway-service

pnpm install          # git hooks

cp .env.example .env.local

docker compose up -d  # Prometheus, Grafana, MailHog

./mvnw spring-boot:run -Dspring-boot.run.profiles=local -P local
# → Gateway API:  http://localhost:8080
# → Actuator:     http://localhost:8081/actuator/health
# → Swagger UI:   http://localhost:8080/swagger-ui.html
```

## Environment Variables

| Variable                        | Default                                       | Description                                         |
| ------------------------------- | --------------------------------------------- | --------------------------------------------------- |
| `SPRING_PROFILES_ACTIVE`        | `local`                                       | Active Spring profile (`local` or `prd`)            |
| `SERVER_PORT`                   | `8080`                                        | Gateway API port                                    |
| `MANAGEMENT_PORT`               | `8081`                                        | Actuator / management port                          |
| `ROLLOUT_MODE`                  | `MULTI_TENANT`                                | `MULTI_TENANT` or `SINGLE_TENANT`                   |
| `IAM_SERVICE_URI`               | `http://localhost:8080`                       | IAM route URI                                       |
| `IAM_JWKS_URI`                  | `http://localhost:8080/.well-known/jwks.json` | JWK Set URI for JWT validation                      |
| `IQKV_IAM_SERVICE_URL`          | `http://localhost:8081`                       | IAM base URL for platform-mode guard                |
| `BILLING_SERVICE_URI`           | `http://localhost:8081`                       | Billing route URI and plan resolver base URL        |
| `BILLING_PLAN_REFRESH_INTERVAL` | `PT10M`                                       | Plan cache refresh interval (ISO-8601)              |
| `AUDIT_SERVICE_URI`             | `http://localhost:8086`                       | Audit service route URI                             |
| `CMS_SERVICE_URI`               | `http://localhost:8085`                       | CMS service route URI                               |
| `AI_CHAT_SERVICE_URI`           | `http://localhost:8087`                       | AI Chat service route URI                           |
| `CORS_ALLOWED_ORIGINS`          | `*`                                           | Allowed CORS origin patterns                        |
| `DEFAULT_TENANT_KEY`            | _(empty)_                                     | Default tenant key injected in `SINGLE_TENANT` mode |
| `IQKV_AUDIT_SOURCE`             | `web-gateway`                                 | Gateway identifier for audit logging                |

> The `local` profile points IAM at `:8082`/`:8083` and Billing at `:8084` so platform
> services can run alongside the gateway on `:8080`. Copy `.env.example` to `.env.local` /
> `.env.uat` / `.env.prd` and fill in values per environment.

## Maven Commands

```bash
./mvnw clean verify                               # Build and test
./mvnw test                                       # Tests only
./mvnw checkstyle:check -Dcheckstyle.skip=false   # Explicit style check
./mvnw test jacoco:report -Djacoco.skip=false     # Coverage report → target/site/jacoco/
./mvnw clean package -P production               # Production build
```

## Docker

```bash
# Infrastructure only (run service from IDE)
docker compose up -d

# Full stack including service container
docker build -t iqkv/foundation-gateway-service:latest .
docker compose -f compose.container.yaml up -d
```

## Monitoring

| Endpoint                         | Description                                                |
| -------------------------------- | ---------------------------------------------------------- |
| `GET /actuator/health`           | Liveness + readiness (`REFUSING_TRAFFIC` on mode mismatch) |
| `GET /actuator/health/liveness`  | Kubernetes liveness probe                                  |
| `GET /actuator/health/readiness` | Kubernetes readiness probe                                 |
| `GET /actuator/prometheus`       | Prometheus scrape endpoint                                 |
| `GET /swagger-ui.html`           | Aggregated API docs (IAM, Billing, Audit, CMS, AI Chat)    |
| `GET /api-docs`                  | Gateway OpenAPI spec                                       |

Custom metrics: `gateway.requests.total`, `gateway.requests.duration`,
`gateway.security.auth.failures.total`, `gateway.rate_limit.hits.total`,
`gateway.downstream.errors.total`. Grafana dashboards in `docker/grafana/`.

## Project Structure

```
src/main/java/com/iqkv/foundation/gatewayservice/
├── GatewayServiceApplication.java
├── infrastructure/
│   ├── config/
│   │   ├── GatewayProperties.java               # iqkv.gateway — public-paths, audit-source
│   │   ├── GatewayConfigurationProperties.java  # iqkv.tenancy / iqkv.iam / iqkv.billing
│   │   ├── PlatformConfigurationProperties.java # iqkv.platform.rollout-mode
│   │   ├── RolloutMode.java                     # MULTI_TENANT | SINGLE_TENANT
│   │   ├── SecurityConfig.java                  # WebFlux security, JWT converter, public paths
│   │   ├── PlatformModeGuardFilter.java         # Startup + 60 s rollout-mode check (HIGHEST)
│   │   ├── PlatformModeValidator[Impl].java     # Startup validation (ApplicationRunner)
│   │   ├── JacksonJsonMapperConfig.java
│   │   └── WebClientConfig.java
│   ├── monitoring/
│   │   ├── GatewayMetrics.java
│   │   └── MonitoringFilter.java                # Request metrics (order -201)
│   └── security/
│       ├── CorrelationIdFilter.java             # order -200
│       ├── HeaderSanitizationFilter.java        # order -190
│       ├── AuditContextFilter.java              # order -180
│       ├── JwtContextPropagationFilter.java     # order -100
│       ├── JwtClaimNames.java
│       ├── TenantContextFilter.java             # order -50
│       ├── TenantContextResolutionPolicy.java
│       └── ResponseTransformationFilter.java    # order MIN+1
├── plan/
│   ├── PlanResolver.java
│   ├── PlanEntitlement.java / PlanFeature.java
│   ├── PlanFeatureGuard.java
│   └── RequiresPlanFeatureFilterFactory.java
└── shared/exception/
    ├── GlobalExceptionHandler.java              # RFC 9457 (order -2)
    ├── GatewayServiceException.java
    └── DownstreamServiceException, RouteNotFoundException, JwtClaimExtractionException,
        RateLimitExceededException, InvalidPlatformModeException, PlanFeatureNotAvailableException
```

> See [AGENTS.md](AGENTS.md) for development patterns and agent guidelines.

---

## License

Apache License 2.0 — see [LICENSE](LICENSE).

## Contributing

[Contributing Guidelines](.github/CONTRIBUTING.md) · [Code of Conduct](.github/CODE_OF_CONDUCT.md)
