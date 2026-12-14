# Repository Guidelines & Agent Instructions

## Overview

This document provides comprehensive guidelines for repository management, development workflows, and collaboration standards for this Maven-based Java project. It serves as a reference for both human developers and AI agents working with this codebase.

**Project:** `foundation-gateway-service` — Reactive API Gateway for the iQKV Foundation platform. It is the single entry point for client traffic and owns all cross-cutting concerns (JWT validation, header sanitization, context propagation, platform-mode consistency, plan-feature enforcement, observability) so downstream services receive a clean request context.
**Package root:** `com.iqkv.foundation.gatewayservice`
**Main class:** `GatewayServiceApplication`

## 🏛️ Repository Structure & Organization

### Actual Project Layout

```
foundation-gateway-service/
├── .github/                          # GitHub workflows and automation
│   └── workflows/                    # CI/CD pipeline definitions
├── docker/                           # Docker support files
│   └── grafana/                      # Grafana dashboards and provisioning
├── docs/                             # Project documentation
│   ├── api/                          # API / routing documentation
│   ├── architecture/                 # Architecture notes
│   └── deployment/                   # Helm / Drone CI deployment guide
├── src/
│   ├── main/
│   │   ├── java/
│   │   │   └── com/iqkv/foundation/gatewayservice/
│   │   │       ├── GatewayServiceApplication.java   # Spring Boot entry point
│   │   │       ├── infrastructure/                  # Cross-cutting technical layer
│   │   │       │   ├── config/                      # @ConfigurationProperties, filters, web config
│   │   │       │   │   ├── GatewayProperties.java
│   │   │       │   │   ├── GatewayConfigurationProperties.java
│   │   │       │   │   ├── PlatformConfigurationProperties.java
│   │   │       │   │   ├── RolloutMode.java
│   │   │       │   │   ├── SecurityConfig.java
│   │   │       │   │   ├── PlatformModeGuardFilter.java
│   │   │       │   │   ├── PlatformModeValidator[Impl].java
│   │   │       │   │   ├── JacksonJsonMapperConfig.java
│   │   │       │   │   └── WebClientConfig.java
│   │   │       │   ├── monitoring/                  # Micrometer metrics
│   │   │       │   │   ├── GatewayMetrics.java
│   │   │       │   │   └── MonitoringFilter.java
│   │   │       │   └── security/                    # Ordered GlobalFilter chain
│   │   │       │       ├── CorrelationIdFilter.java
│   │   │       │       ├── HeaderSanitizationFilter.java
│   │   │       │       ├── AuditContextFilter.java
│   │   │       │       ├── JwtContextPropagationFilter.java
│   │   │       │       ├── JwtClaimNames.java
│   │   │       │       ├── TenantContextFilter.java
│   │   │       │       ├── TenantContextResolutionPolicy.java
│   │   │       │       └── ResponseTransformationFilter.java
│   │   │       ├── plan/                            # Billing plan entitlement enforcement
│   │   │       │   ├── PlanResolver.java
│   │   │       │   ├── PlanEntitlement.java
│   │   │       │   ├── PlanFeature.java
│   │   │       │   ├── PlanFeatureGuard.java
│   │   │       │   └── RequiresPlanFeatureFilterFactory.java
│   │   │       └── shared/
│   │   │           └── exception/                   # RFC 9457 problem mapping
│   │   │               ├── GlobalExceptionHandler.java
│   │   │               ├── GatewayServiceException.java
│   │   │               └── DownstreamServiceException, RouteNotFoundException,
│   │   │                   JwtClaimExtractionException, RateLimitExceededException,
│   │   │                   InvalidPlatformModeException, PlanFeatureNotAvailableException
│   │   └── resources/
│   │       ├── application.yml                      # Base configuration + route definitions
│   │       ├── application-local.yml                # Local dev profile
│   │       ├── application-prd.yml                  # Production profile
│   │       ├── logback-spring.xml                   # Text (default) / JSON (uat, prd) logging
│   │       └── META-INF/spring-configuration-metadata.json
│   └── test/
│       └── java/com/iqkv/foundation/gatewayservice/
│           ├── GatewayServiceApplicationTests.java  # Context load smoke test
│           ├── IntegrationTest.java                 # @SpringBootTest + test profile
│           ├── TechnicalStructureTest.java          # ArchUnit onion architecture validation
│           ├── infrastructure/config/               # Config, rollout mode, filter tests
│           ├── infrastructure/security/             # Filter behaviour tests
│           └── shared/exception/                    # Exception mapping tests
├── compose.yaml                      # Full local dev stack
├── compose.base.yaml                 # Base services (postgres, rabbitmq, prometheus, grafana)
├── compose.container.yaml            # App container compose
├── Dockerfile                        # Multi-stage build (temurin:25 jdk → jre)
├── pom.xml                           # Maven build (parent: boot-parent-pom 0.24.72)
├── .env.example                      # Environment variable template
└── AGENTS.md                         # This file
```

**Package structure per concern:**

This service is **not** organised into DDD bounded contexts. It is a thin, reactive edge service, so the layout is grouped by technical concern:

- `infrastructure/config/` — Spring beans, `@ConfigurationProperties`, and the platform-mode guard/validator.
- `infrastructure/security/` — the ordered `GlobalFilter` chain. Ordering is load-bearing; see the Filter Chain section below.
- `infrastructure/monitoring/` — Micrometer metric registry and the request-metrics filter.
- `plan/` — cached billing-plan entitlements and the route/feature gates built on top of them.
- `shared/exception/` — the RFC 9457 `ProblemDetail` exception handler and typed exceptions.

There is **no persistence layer**. The gateway holds no database, no JPA/MyBatis, and no Liquibase changelogs. All state is either per-request (exchange attributes) or in-memory caches (`PlanResolver`) refreshed from downstream services.

### Filter Chain

`GlobalFilter` beans implement `Ordered`. Lower order values run first on the request path and last on the response path. The canonical order is:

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

Spring Security OAuth2 Resource Server validates the JWT signature (RS256 via JWKS) before `JwtContextPropagationFilter` runs. Ordering, not just correctness of each filter, is security-critical — a filter placed before `HeaderSanitizationFilter` can observe spoofable headers, and one placed after can miss context enrichment.

### Routes

Routes are defined under `spring.cloud.gateway.server.webflux.routes` in `application.yml`. Each downstream service gets a `*-api` catch-all plus an `*-api-docs` route whose `RewritePath` maps the public `/api/v1/{service}/api-docs` onto the service's `/api-docs` (so Swagger UI can aggregate specs). Auth is **not** set on the route — it is governed by `iqkv.gateway.public-paths` in `SecurityConfig` (see Security Guidelines).

| Route id             | Downstream (env, default port)         | Path predicate                   | Auth                        |
| -------------------- | --------------------------------------- | -------------------------------- | --------------------------- |
| `iam-api-docs`       | IAM (`IAM_SERVICE_URI`, 8080)           | `/api/v1/iam/api-docs`           | public                      |
| `iam-jwks`           | IAM (`IAM_SERVICE_URI`, 8080)           | `/.well-known/**`                | public                      |
| `iam-api`            | IAM (`IAM_SERVICE_URI`, 8080)           | `/api/v1/iam/**`                 | public (UI dev)             |
| `billing-api-docs`   | Billing (`BILLING_SERVICE_URI`, 8081)   | `/api/v1/billing/api-docs`       | public                      |
| `billing-webhooks`   | Billing (`BILLING_SERVICE_URI`, 8081)   | `/api/v1/billing/webhooks/**`    | public (Stripe signature)   |
| `billing-api`        | Billing (`BILLING_SERVICE_URI`, 8081)   | `/api/v1/billing/**`             | JWT (`TENANT_OWNER`)        |
| `audit-api-docs`     | Audit (`AUDIT_SERVICE_URI`, 8086)       | `/api/v1/audit/api-docs`         | public                      |
| `audit-api`          | Audit (`AUDIT_SERVICE_URI`, 8086)       | `/api/v1/audit/**`               | JWT (`PLATFORM_ADMIN`)      |
| `cms-api-docs`       | CMS (`CMS_SERVICE_URI`, 8085)           | `/api/v1/cms/api-docs`           | public                      |
| `cms-api`            | CMS (`CMS_SERVICE_URI`, 8085)           | `/api/v1/cms/**`                 | mixed (`/pages/**` public)  |
| `catalog-api-docs`   | Catalog (`CATALOG_SERVICE_URI`, 8088)   | `/api/v1/catalog/api-docs`       | JWT                         |
| `catalog-api`        | Catalog (`CATALOG_SERVICE_URI`, 8088)   | `/api/v1/catalog/**`             | JWT                         |
| `aichat-api-docs`    | AI Chat (`AI_CHAT_SERVICE_URI`, 8087)   | `/api/v1/aichat/api-docs`        | public                      |
| `aichat-api`         | AI Chat (`AI_CHAT_SERVICE_URI`, 8087)   | `/api/v1/aichat/**`              | mixed (`/ping` public)      |
| `salesroom-api-docs` | Salesroom (`SALESROOM_SERVICE_URI`, 8089) | `/api/v1/salesroom/api-docs`     | public                      |
| `salesroom-api`      | Salesroom (`SALESROOM_SERVICE_URI`, 8089) | `/api/v1/salesroom/**`           | mixed (`/ping` public)      |

Each `uri` is env-overridable via its `*_SERVICE_URI` variable. LLM-backed routes carry per-route `metadata` timeouts: `catalog-api` 120 s, `aichat-api` 180 s, `salesroom-api` 30 s (with a 5 s `connect-timeout`). The single `default-filters` entry dedupes CORS response headers. A global CORS policy is applied to `[/**]`.

## Execution Discipline

- Root cause first. Fix the real entry point, not a bypass around it.
- Read complete affected modules, callers, and tests before editing.
- After two identical failures without new evidence, change approach — do not retry blindly.
- Check relevant prerequisites early (`./mvnw verify`). Parallelize independent work.
- Behavior proven and required gates green: finish. No speculative scope growth.

## Minimal Change Discipline

Solve the whole problem with the least new code. The best code is the code never written.

### Scope before you write

Read the task and the code it touches. List every place the change must reach: callers, tests, fixtures, config, exports. Check what it could break for users: requests it would block or misroute, downstream services that stop receiving context, callers that stop working. That is scope. Extra features are not.

### Pick the smallest complete change

Take the first option that fully works:

1. Does it need to exist? Drop features, options and flexibility nobody asked for — name them in one line so the user can decide.
2. Already in this codebase (helper, component, filter, pattern)? Use it the way the surrounding code does.
3. Standard library or platform feature? Use it, unless the project has its own.
4. An installed dependency? Use it. Never add a dependency for a few lines.
5. Can it be one line a reader gets at a glance? One line.
6. Otherwise: the minimum code that works.

Be lazy about the solution, never about the change itself:

- Finish every part the task needs, including the callers, tests and fixtures the change breaks.
- No abstraction, wrapper, option, config, boilerplate or "for later" code nobody asked for. Keep values in the form the platform already gives you. Deletion beats addition. Keep the layers, interfaces and conventions the codebase already has.
- The shortest working diff wins, once you know everything it must touch. A one-liner that needs decoding is not short.
- Comment only the why the code cannot show, in one line.
- Bug fix: grep every caller of the function you touch, then fix the root cause once in the shared code.
- Code you move or merge keeps its error handling and validation.
- Between options of equal size, take the one that is correct on edge cases.
- New non-trivial logic (a branch, a loop, a parser, money or security, or a whole new filter) leaves one small test or an assert-based self-check. Trivial changes need none.
- A shortcut with a known limit gets a one-line comment: `shortcut: <the limit>, <when to upgrade>`.
- Push back when the need does not justify a part: state the smaller option in one line instead of building the bigger one silently.

Never cut: validation at trust boundaries, error handling that prevents data loss, security, accessibility, anything the user explicitly asked for.

### Token discipline

- Locate with Grep/Glob, then read only the ranges you need — not whole trees or whole files.
- Prefer editing existing files to creating new ones; reuse code that is already there before writing.
- Never paste file contents back in a reply. Cite the path and lines.
- Keep replies to the outcome: what changed, what passed, any risk (see AI Communication Standards).

## Security

- Keep credentials, tokens, and private config out of commits, logs, and shared text.
- Flag files likely to contain secrets (`.env`, `application-local.yml`) before staging.
- No hardcoded secrets — use environment variables or Spring config properties.
- Security filters (`HeaderSanitizationFilter`, `AuditContextFilter`, `JwtContextPropagationFilter`, `TenantContextFilter`) are on the critical path — verify ordering and completeness after any filter chain change.
- The always-stripped inbound header set (`HeaderSanitizationFilter.ALWAYS_STRIP`) is an allow-by-exception defence against identity spoofing — never remove an entry without confirming no downstream service trusts it.
- Use exact or pinned dependency versions. Flag unusual package names before installing.
- Never bypass `--no-verify` unless explicitly requested.

## Commit Standards

Format: `type(scope): subject`

- Subject: imperative, lowercase, no trailing period, ≤ 72 chars
- Types: `feat`, `fix`, `improvement`, `refactor`, `docs`, `test`, `chore`, `ci`, `perf`, `revert`
- Scope: affected area (e.g., `routing`, `security`, `filter`, `config`, `monitoring`, `platform-mode`, `plan`)
- For `fix`: describe the symptom and trigger, not the code change
    - ✅ `fix(filter): correlation ID not propagated when downstream returns 4xx`
    - ❌ `fix(filter): pass header in error path`

Examples:

- `feat(routing): add aichat route with extended response timeout`
- `fix(security): JWT propagation filter skips OPTIONS preflight requests`
- `refactor(config): consolidate gateway properties into single config class`
- `chore(deps): update spring-boot to 4.0.0`

## 🤖 AI Agent Guidelines

### AI Communication Standards

**CRITICAL: Agents must communicate concisely and avoid unnecessary verbosity.**

#### Response Length Guidelines

```yaml
summaries:
    max_length: "2-3 sentences"
    focus: "What was done, not how it was done"
    avoid: "Bullet point lists, detailed recaps, obvious statements"

explanations:
    when_detailed: "Complex technical concepts, architecture decisions, security implications"
    when_brief: "Simple changes, routine operations, status updates"

verification:
    format: "Minimal wording - state outcome only"
    example: "Tests pass. Coverage at 65%."
    avoid: "Lengthy descriptions of what was verified"
```

#### Prohibited Outputs

**NEVER create these files:**

- ❌ `SUMMARY.md` - Auto-generated work summaries
- ❌ `CHANGES.md` - Change documentation (use commit messages)
- ❌ `REVIEW.md` - Code review summaries
- ❌ `ANALYSIS.md` - Analysis reports (communicate directly)
- ❌ Any markdown file documenting agent work unless explicitly requested

**Why:** These files create noise, clutter the repository, and provide no value. Use commit messages and direct communication instead.

#### Concise vs Verbose Examples

**❌ VERBOSE (Don't do this):**

```
I have successfully completed the implementation of the new gateway filter.
Here's a comprehensive summary of everything I did:

• Created a new TenantHeaderFilter class
• Implemented the filter method with proper validation
• Added header propagation logic
• Created comprehensive unit tests
• Updated the OpenAPI documentation

All tests are passing successfully and the code is ready for review.
```

**✅ CONCISE (Do this):**

```
Added tenant header propagation filter. Tests pass, coverage at 68%.
```

#### When to Be Detailed

Provide detailed explanations ONLY for:

1. **Complex Architecture Decisions**
2. **Security Implications**
3. **Breaking Changes**
4. **Non-Obvious Technical Choices**

#### Response Templates

**For Simple Changes:**

```
Changed X to Y. Tests pass.
```

**For Bug Fixes:**

```
Fixed [issue]. Root cause: [brief explanation]. Added regression test.
```

**For New Features:**

```
Implemented [feature]. Includes [key components]. Tests pass, coverage [X]%.
```

**For Refactoring:**

```
Refactored [component] to [improvement]. No behavior changes. Tests pass.
```

#### Communication Principles

1. **Action-Oriented**: Focus on what was done, not the process
2. **Results-First**: State the outcome immediately
3. **No Redundancy**: Don't repeat what's obvious from the code
4. **No Meta-Commentary**: Don't describe your own actions
5. **Trust the User**: They can read code; don't explain obvious changes
6. **Verification is Brief**: "Tests pass" is sufficient

### Technology Stack Context

This is the confirmed technology stack. Do not assume alternatives — read the actual dependencies before making recommendations.

**Runtime & Framework**

- Java 25 with modern features (records, pattern matching, text blocks, `var`, `final` parameters)
- **Spring Cloud Gateway (WebFlux)** — `spring-cloud-starter-gateway-server-webflux`; the whole request path is reactive and non-blocking. Do not add blocking calls to filters.
- Spring Boot 4.x (parent: `com.iqkv:boot-parent-pom:0.24.72`)
- Maven for build management; `.mvn/` wrapper present (`./mvnw`)
- `@SpringBootApplication`, `@EnableScheduling`, `@EnableConfigurationProperties` on the main class

**Security**

- Spring Security (`spring-boot-starter-security`) — `@EnableWebFluxSecurity`; stateless `SecurityWebFilterChain`
- OAuth2 Resource Server (`spring-boot-starter-oauth2-resource-server`) — validates Bearer JWTs via JWKS URI (`spring.security.oauth2.resourceserver.jwt.jwk-set-uri`)
- `ReactiveJwtAuthenticationConverter` maps the `authorities` JWT claim to `SimpleGrantedAuthority`
- CSRF, HTTP Basic, and form login are disabled — the gateway is a stateless edge proxy

**Validation**

- `spring-boot-starter-validation` — used to validate `@ConfigurationProperties`

**JSON**

- **Jackson 3** (`tools.jackson.*`, not `com.fasterxml.jackson.*`) — a `JsonMapper` bean is provided by `JacksonJsonMapperConfig`. Use the Jackson 3 package names and API in new code.

**HTTP Client**

- `WebClient.Builder` bean (`WebClientConfig`) — used by `PlatformModeGuardFilter` (IAM `/actuator/info`) and `PlanResolver` (billing plans API)

**Plan Entitlement**

- In-memory cached plan entitlements (`PlanResolver`) refreshed from the billing service; no billing-library dependency. The local model is `PlanEntitlement` / `PlanFeature`.

**Observability**

- Spring Boot Actuator — `/actuator/health`, `/actuator/info`, `/actuator/metrics`, `/actuator/prometheus` on the management port `8081`
- Micrometer + Prometheus registry — custom `GatewayMetrics` (`gateway.requests.total`, `gateway.requests.duration`, `gateway.security.auth.failures.total`, `gateway.rate_limit.hits.total`, `gateway.downstream.errors.total`)
- Logstash Logback encoder — structured JSON logs (text by default, JSON for `uat`/`prd`)
- Git commit ID plugin — build info in `/actuator/info`

**API Documentation**

- SpringDoc OpenAPI WebFlux UI (`springdoc-openapi-starter-webflux-ui`)
- Aggregated Swagger UI at `/swagger-ui.html`; gateway spec at `/api-docs`. Downstream specs are proxied through route-level `RewritePath` routes (`/api/v1/{service}/api-docs` → `/api-docs`).

**Error Responses**

- RFC 9457 `ProblemDetail` via `GlobalExceptionHandler` (a `WebExceptionHandler` at order `-2`)

**Build & Quality**

- Checkstyle (skipped by default via `checkstyle.skip=true`)
- JaCoCo (skipped by default via `jacoco.skip=true`) — 80% instruction/line/branch rule configured with excludes for `*Application`, `infrastructure/config/**`, `shared/exception/**`
- ArchUnit (`archunit-junit5`) for architecture validation
- Qulice available via the `use-qulice` Maven profile

## 📋 Development Standards

### Branch Strategy

```
main (production-ready code)
├── develop (main development branch)
├── feature/* (new features)
├── bugfix/* (bug fixes)
├── improvement/* (enhancements)
├── hotfix/* (production fixes)
└── rfc/* (request for comments)
```

### Branch Naming Conventions

```bash
feature/add-aichat-route
bugfix/fix-tenant-header-leak-on-refresh
improvement/optimize-plan-cache-refresh
hotfix/critical-platform-mode-bypass
rfc/new-rate-limiting-filter
```

### Commit Message Format (Conventional Commits)

**Format:**

```
type(scope): subject

[optional body]

[optional footer]
```

**Allowed Types:** `feat`, `fix`, `rfc`, `docs`, `style`, `improvement`, `refactor`, `perf`, `test`, `chore`, `build`, `ci`, `revert`

**Scope examples for this project:** `routing`, `security`, `filter`, `config`, `monitoring`, `platform-mode`, `plan`, `docs`, `deps`

**Rules:**

- Subject line: 6–220 characters, imperative mood, no trailing period
- Use lowercase for type and scope

**Examples:**

```bash
feat(routing): add audit and cms proxy routes

fix(security): sanitize X-Plan-Code before JWT propagation

perf(plan): cache plan entitlements with PT10M refresh interval

refactor(filter): extract tenant resolution into policy interface
```

### AI Commit Message Generation

After completing multi-file changes, AI agents should present a commit message for review before applying it:

```
Here's the suggested commit message:

---
feat(plan): add RequiresPlanFeature route filter

Gates routes on cached plan entitlements and returns 402
Payment Required when the required feature is absent.
---

Accept, modify, or reject?
```

### Code Quality Standards

#### Java Code Standards (Java 25)

**No Lombok.** All dependency injection uses explicit constructor injection. All fields are `final`.

```java
@Component
public class ExampleFilter implements GlobalFilter, Ordered {

  private static final Logger log = LoggerFactory.getLogger(ExampleFilter.class);

  private final GatewayProperties gatewayProperties;

  public ExampleFilter(final GatewayProperties gatewayProperties) {
    this.gatewayProperties = gatewayProperties;
  }

  @Override
  public Mono<Void> filter(final ServerWebExchange exchange, final GatewayFilterChain chain) {
    // ...
    return chain.filter(exchange);
  }

  @Override
  public int getOrder() {
    return -100;
  }
}
```

**Use `final` on parameters and local variables where practical:**

```java
final var correlationId = exchange.getAttribute(CorrelationIdFilter.CORRELATION_ID_ATTRIBUTE);
exchange.getResponse().getHeaders().set("X-Correlation-ID", correlationId);
```

**Modern Java features in active use:**

```java
// Records for immutable configuration and models
public record PlanEntitlement(int maxUsers, int maxProjects, Set<String> features, String pricingModel) {
  public boolean has(final String code) {
    return features.contains(code);
  }
}

// Pattern matching
if (throwable instanceof ResponseStatusException rse) {
  log.debug("Downstream status: {}", rse.getStatusCode());
}

// Switch expressions
final int order = switch (mode) {
  case MULTI_TENANT -> -50;
  case SINGLE_TENANT -> -40;
};

// Text blocks for JSON responses
var body = """
    {"status":503,"title":"Refusing traffic"}
    """;
```

**@ConfigurationProperties — use validated records, not classes:**

```java
@Validated
@ConfigurationProperties(prefix = "iqkv.gateway")
public record GatewayProperties(
    @NotNull List<String> publicPaths,
    @NotBlank String auditSource
) {
  public GatewayProperties {
    if (auditSource == null || auditSource.isBlank()) {
      auditSource = "web-gateway";
    }
  }
}
```

Nested `@ConfigurationProperties` groups (tenancy, IAM, billing) live in `GatewayConfigurationProperties`. Platform rollout mode is bound by `PlatformConfigurationProperties` as a typed `RolloutMode` enum (`MULTI_TENANT` | `SINGLE_TENANT`).

#### Global Filter Pattern

Every cross-cutting concern is an ordered `GlobalFilter`. Two things matter: what it does, and where it sits in the chain.

```java
@Component
public class ExampleContextFilter implements GlobalFilter, Ordered {

  static final String HEADER = "X-Example";

  private final GatewayMetrics metrics;

  public ExampleContextFilter(final GatewayMetrics metrics) {
    this.metrics = metrics;
  }

  @Override
  public Mono<Void> filter(final ServerWebExchange exchange, final GatewayFilterChain chain) {
    final var request = exchange.getRequest();
    if (request.getHeaders().containsKey(HEADER)) {
      return chain.filter(exchange.mutate()
          .request(request.mutate().headers(h -> h.remove(HEADER)).build())
          .build());
    }
    return chain.filter(exchange);
  }

  @Override
  public int getOrder() {
    return -190;
  }
}
```

**Rules for filters:**

- Read the request with `exchange.getRequest()`; mutate via `exchange.mutate().request(...).build()` — do not mutate the immutable request in place.
- Response headers must be set in a `beforeCommit` hook on `exchange.getResponse()`, not after `chain.filter(...)` resolves, to survive error paths.
- Keep the filter non-blocking. No `.block()`.
- Choose an order value consistent with the canonical chain (see Filter Chain above); document why if you insert between existing filters.

#### Security Configuration Pattern

`SecurityConfig` is a `@Configuration` + `@EnableWebFluxSecurity` class producing a `SecurityWebFilterChain`:

```java
@Bean
SecurityWebFilterChain springSecurityFilterChain(final ServerHttpSecurity http,
                                                 final GatewayProperties gatewayProperties) {
  return http
      .csrf(ServerHttpSecurity.CsrfSpec::disable)
      .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
      .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
      .authorizeExchange(exchange -> exchange
          .pathMatchers(HttpMethod.OPTIONS, "/**").permitAll()
          .pathMatchers(gatewayProperties.publicPaths().toArray(String[]::new)).permitAll()
          .anyExchange().authenticated())
      .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(converter)))
      .exceptionHandling(handling -> handling
          .authenticationEntryPoint(new HttpStatusServerEntryPoint(HttpStatus.UNAUTHORIZED))
          .accessDeniedHandler(new HttpStatusServerAccessDeniedHandler(HttpStatus.FORBIDDEN)))
      .build();
}
```

New public endpoints must be added to `iqkv.gateway.public-paths` in `application.yml`, not hardcoded in `SecurityConfig`.

#### Exception Handling Pattern

All error mapping goes through `GlobalExceptionHandler` (extends `WebExceptionHandler`, `@Order(-2)`), producing RFC 9457 `ProblemDetail` bodies. Typed exceptions extend `GatewayServiceException` (abstract base) in `shared/exception/`.

```java
private Mono<Void> writeProblem(final ServerWebExchange exchange, final ProblemDetail detail) {
  exchange.getResponse().setStatusCode(HttpStatus.valueOf(detail.getStatus()));
  exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
  return exchange.getResponse().writeWith(Mono.just(exchange.getResponse()
      .bufferFactory().wrap(jsonMapper.writeValueAsBytes(detail))));
}
```

| Exception                          | Status | Notes                          |
| ---------------------------------- | ------ | ------------------------------ |
| `RouteNotFoundException`           | `404`  | No matching route              |
| `DownstreamServiceException`       | `502`  | Downstream call failed         |
| `JwtClaimExtractionException`      | `401`  | Missing/invalid required claim |
| `InvalidBearerTokenException`      | `401`  | Bad JWT from resource server   |
| `RateLimitExceededException`       | `429`  | Rate limit breached            |
| `PlanFeatureNotAvailableException` | `403`  | Body carries `featureCode`     |
| `ResponseStatusException`          | as-is  | Fallback passthrough           |

#### Import Order (Checkstyle Enforced)

```java
// 1. Static imports — alphabetically sorted
import static org.assertj.core.api.Assertions.assertThat;

// 2. Jakarta / Java standard library — alphabetically sorted
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.List;

// 3. Third-party / project libraries — alphabetically sorted
import com.iqkv.foundation.gatewayservice.shared.exception.RouteNotFoundException;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.web.server.ServerWebExchange;
import tools.jackson.databind.json.JsonMapper;
```

**Import Rules:**

- Separate each group with a blank line
- Alphabetically sorted within each group
- No wildcard imports (`import java.util.*`)
- No unused imports
- No line-wrapped import or package statements

### Maven Command Best Practices for AI Agents

**Checkstyle and JaCoCo are disabled by default in `pom.xml` (`checkstyle.skip=true`, `jacoco.skip=true`).** Run plain `./mvnw` commands during development; enable the gates explicitly when you need them.

```yaml
workflow:
    1. develop: "./mvnw test — fast feedback, style and coverage skipped by default"
    2. style: "./mvnw checkstyle:check -Dcheckstyle.skip=false in a focused pass"
    3. coverage: "./mvnw test jacoco:report -Djacoco.skip=false"
    4. commit: "CI enforces Checkstyle and coverage automatically"
```

```bash
# ✅ Development and testing
./mvnw test
./mvnw clean verify

# ✅ Explicit style check when ready to commit
./mvnw checkstyle:check -Dcheckstyle.skip=false

# ✅ Coverage report
./mvnw test jacoco:report -Djacoco.skip=false

# ✅ Production build
./mvnw clean package -P production
```

## 🔒 Security Guidelines

### Security Architecture Overview

This service is the platform's trust boundary. It is the only component that turns an unauthenticated client request into an authenticated, context-enriched downstream request. Any change touching authentication, the filter chain, header handling, or tenant/plan context must be treated as high-risk.

**Request lifecycle:**

1. `PlatformModeGuardFilter` verifies the platform rollout mode matches IAM (blocks with `503` on mismatch).
2. Spring Security validates the Bearer JWT (RS256 via JWKS) unless the path is public.
3. `CorrelationIdFilter` establishes `X-Correlation-ID`.
4. `HeaderSanitizationFilter` strips all spoofable context headers from the inbound request.
5. `AuditContextFilter` derives audit context (IP, User-Agent, source).
6. `JwtContextPropagationFilter` extracts claims and sets trusted downstream headers.
7. `TenantContextFilter` injects the default tenant in `SINGLE_TENANT` mode when no tenant context exists.
8. The route filter (e.g. `RequiresPlanFeature`) may reject the request.
9. `ResponseTransformationFilter` adds security headers and echoes the correlation ID.

### Downstream Headers (Trust Model)

After the filter chain, downstream services can trust these headers unconditionally — the gateway strips them from every inbound request before setting them:

| Header               | Source                                     |
| -------------------- | ------------------------------------------ |
| `X-User-ID`          | JWT `user_id` claim                        |
| `X-User-Email`       | JWT `email` claim                          |
| `X-User-Authorities` | JWT `authorities` claim (comma-joined)     |
| `X-Tenant-ID`        | JWT `tenant_id` claim / default tenant key |
| `X-Plan-Code`        | JWT `plan_code` claim                      |
| `X-Correlation-ID`   | Generated / propagated                     |
| `X-Audit-IP`         | Client IP (`X-Forwarded-For` first hop)    |
| `X-Audit-UA`         | Client `User-Agent`                        |
| `X-Audit-Source`     | `iqkv.gateway.audit-source`                |

**Always-stripped inbound set** (`HeaderSanitizationFilter.ALWAYS_STRIP`): `X-User-ID`, `X-Username`, `X-User-Email`, `X-User-Authorities`, `X-User-Permissions`, `X-Organization-ID`, `X-Plan-Code`, `X-Audit-IP`, `X-Audit-UA`, `X-Audit-Source`, and `X-Tenant-ID`.

**Tenant-header allow-list** (`TENANT_HEADER_ALLOWED_PATHS`): `X-Tenant-ID` is preserved on `/api/v1/iam/auth/signin` and `/api/v1/iam/auth/refresh` (and `/api/v1/iam/ws*` WebSocket paths) because those unauthenticated flows need the header to select a tenant.

### JWT Claims Consumed

The gateway reads the following claims (`JwtClaimNames`) — it does not generate tokens:

```
user_id       — UUID
email         — user email
tenant_id     — tenant key (absent for platform admin tokens)
plan_code     — active billing plan code
authorities   — list of authority strings
```

### Platform Mode Consistency

`PlatformModeGuardFilter` and `PlatformModeValidator` enforce that `iqkv.platform.rollout-mode` matches IAM's published `platform.rollout-mode` (`/actuator/info`):

- Validated once at startup (`PlatformModeValidator`, `ApplicationRunner` at `HIGHEST_PRECEDENCE`; throws `InvalidPlatformModeException` on mismatch).
- Re-validated every 60 s by `PlatformModeGuardFilter`.
- On mismatch the filter sets readiness to `REFUSING_TRAFFIC` and rejects requests with a `503` JSON body.
- Transient IAM unavailability fails open (last known good state is retained) — do not change this to fail-closed without a deliberate decision.

### Plan Feature Enforcement

- `PlanResolver` fetches `GET /api/v1/billing/internal/plans` at startup and refreshes on `iqkv.billing.plan-refresh-interval` (default `PT10M`). It keeps the last good map when billing is unreachable.
- `RequiresPlanFeatureFilterFactory` is a route filter (`RequiresPlanFeature=<feature_code>`) that reads `X-Plan-Code` and returns `402 Payment Required` when the feature is absent.
- `PlanFeatureGuard.require(planCode, featureCode)` is the programmatic gate; it throws `PlanFeatureNotAvailableException` (`403`).

### Security Checklist

```yaml
authentication:
  - [ ] JWT signature validated via JWKS — never trust an unsigned/decoded token
  - [ ] Public paths added only via iqkv.gateway.public-paths, never hardcoded
  - [ ] OPTIONS preflight remains permitted

authorization:
  - [ ] New routes reviewed for correct Auth classification (public / JWT / mixed)
  - [ ] Downstream admin-only endpoints rely on gateway JWT forwarding, not on trust alone

header_integrity:
  - [ ] Any new context header is added to HeaderSanitizationFilter.ALWAYS_STRIP
  - [ ] Tenant-header allow-list changes are justified and documented
  - [ ] JwtContextPropagationFilter sets headers only after successful validation

input_validation:
  - [ ] @Valid on all @ConfigurationProperties records
  - [ ] Downstream request bodies are not altered by the gateway

data_protection:
  - [ ] JWTs and secrets are never logged
  - [ ] Secrets injected via environment variables (see .env.example)
  - [ ] .env.local is gitignored

platform_integrity:
  - [ ] Rollout-mode guard remains fail-open on transient IAM outage
  - [ ] REFUSING_TRAFFIC readiness only set on a confirmed mismatch
```

### Security Testing Patterns

```java
@Test
@DisplayName("Should strip spoofed X-User-ID from inbound request")
void shouldStripSpoofedUserIdHeader() {
  // Arrange
  final var exchange = MockServerWebExchange.from(
      MockServerHttpRequest.get("/api/v1/billing/invoices")
          .header("X-User-ID", "spoofed-id")
          .build());

  // Act
  filter.filter(exchange, chain).block();

  // Assert
  assertThat(exchange.getRequest().getHeaders().containsKey("X-User-ID")).isFalse();
}

@Test
@DisplayName("Should preserve X-Tenant-ID on the signin path")
void shouldPreserveTenantHeaderOnSignin() {
  final var exchange = MockServerWebExchange.from(
      MockServerHttpRequest.post("/api/v1/iam/auth/signin")
          .header("X-Tenant-ID", "tenant-key")
          .build());

  filter.filter(exchange, chain).block();

  assertThat(exchange.getRequest().getHeaders().getFirst("X-Tenant-ID")).isEqualTo("tenant-key");
}
```

## 🧪 Testing Standards

### Test Types and When to Use Each

| Type         | Base                             | Scope                             | When to use                              |
| ------------ | -------------------------------- | --------------------------------- | ---------------------------------------- |
| Unit         | plain JUnit 5                    | Single class, deps mocked         | Filter logic, config binding, exceptions |
| Integration  | `IntegrationTest`                | Full Spring context, test profile | Multi-filter behaviour, context load     |
| Architecture | `@AnalyzeClasses` (ArchUnit)     | Bytecode analysis                 | Enforce package dependency rules         |
| Smoke        | `GatewayServiceApplicationTests` | Context load only                 | Verify context starts without errors     |

### Unit Tests (AAA Pattern)

Use `@ExtendWith(MockitoExtension.class)` where mocks are needed. Inject dependencies via constructor — **do not use `@InjectMocks`**. Instantiate the class under test manually in `@BeforeEach`. For filter tests, drive the filter with `MockServerWebExchange` and a terminal `GatewayFilterChain`.

```java
@ExtendWith(MockitoExtension.class)
@DisplayName("AuditContextFilter Unit Tests")
class AuditContextFilterTest {

  private AuditContextFilter filter;

  @BeforeEach
  void setUp() {
    filter = new AuditContextFilter();
  }

  @Test
  @DisplayName("Should set X-Audit-IP from the first X-Forwarded-For hop")
  void shouldSetAuditIpFromForwardedFor() {
    // Arrange
    final var exchange = MockServerWebExchange.from(
        MockServerHttpRequest.get("/api/v1/billing/invoices")
            .header("X-Forwarded-For", "203.0.113.7, 10.0.0.1")
            .build());

    // Act
    filter.filter(exchange, e -> Mono.empty()).block();

    // Assert
    assertThat(exchange.getRequest().getHeaders().getFirst("X-Audit-IP")).isEqualTo("203.0.113.7");
  }
}
```

**Key rules for unit tests:**

- `@DisplayName` on every test — describe the business expectation, not the method call
- Use `assertThatThrownBy` (AssertJ) for exception assertions — not `assertThrows`
- Use `lenient()` for stubs that may not be called in all test paths
- Use `verifyNoInteractions(mock)` to assert a dependency was never touched
- Block on the returned `Mono`/`Flux` with `.block()` in tests only — never in production code

### Integration Tests

Use the `IntegrationTest` composite annotation. It combines `@SpringBootTest(classes = GatewayServiceApplication.class)` and `@ActiveProfiles("test")`.

```java
@IntegrationTest
@DisplayName("Gateway security integration tests")
class GatewaySecurityIntegrationTest {

  @Autowired
  private ApplicationContext context;

  @Test
  @DisplayName("Should load the full gateway context")
  void shouldLoadContext() {
    assertThat(context).isNotNull();
  }
}
```

The `test` profile (`application-test.yml`) points the JWKS URI at a local endpoint and defines a minimal `iqkv.gateway.public-paths` list; it needs no database.

### Architecture Tests (ArchUnit)

`TechnicalStructureTest` enforces the onion architecture using ArchUnit's built-in `onionArchitecture()` rule with `withOptionalLayers(true)`.

```java
@AnalyzeClasses(packagesOf = GatewayServiceApplication.class, importOptions = DoNotIncludeTests.class)
class TechnicalStructureTest {

  @ArchTest
  static final ArchRule respectsTechnicalArchitectureLayers = onionArchitecture()
      .withOptionalLayers(true)
      .ignoreDependency(belongToAnyOf(GatewayServiceApplication.class), alwaysTrue());
}
```

**What this enforces:** inner layers must not depend on outer layers; `withOptionalLayers(true)` means the thin service does not need every layer populated.

Run architecture tests in isolation:

```bash
./mvnw test -Dtest=TechnicalStructureTest
```

### Quality Gates

```yaml
test_coverage:
    rule: "80% instruction (BUNDLE) and 80% line/branch (CLASS)"
    excludes: "*Application, infrastructure/config/**, shared/exception/**"
    note: "JaCoCo is skipped by default (jacoco.skip=true); enable explicitly"
    report: "target/site/jacoco/index.html"

code_style:
    tool: "Checkstyle"
    enforcement: "./mvnw checkstyle:check -Dcheckstyle.skip=false — build fails on violations"

architecture:
    tool: "ArchUnit"
    test: "TechnicalStructureTest"
    rule: "onionArchitecture() — inner layers must not depend on outer layers"
```

```bash
# Run all tests
./mvnw test

# Run a specific test class
./mvnw test -Dtest=AuditContextFilterTest

# Run architecture tests only
./mvnw test -Dtest=TechnicalStructureTest

# Generate coverage report
./mvnw test jacoco:report -Djacoco.skip=false

# Full verify with all checks (pre-commit)
./mvnw clean verify -Dcheckstyle.skip=false -Djacoco.skip=false
```

## 🔄 Workflow Management

### Pull Request Guidelines

#### PR Title Format

```
type(scope): description

Examples:
feat(routing): add aichat route with extended timeout
fix(security): strip X-Plan-Code before JWT propagation
docs(api): document audit and cms proxy routes
refactor(config): consolidate tenancy/iam/billing properties
```

#### PR Description Template

```markdown
## Description

Brief description of changes and motivation.

## Type of Change

- [ ] Bug fix
- [ ] New feature
- [ ] Breaking change
- [ ] Documentation update
- [ ] Performance improvement
- [ ] Refactoring

## Changes Made

- List specific changes
- Include affected filters / routes / config

## How Has This Been Tested?

- [ ] Unit tests added/updated
- [ ] Integration tests added/updated
- [ ] Manual testing performed

## Test Coverage

- Current coverage: X%
- Coverage change: +/-X%

## Checklist

- [ ] Code follows style guidelines (mvn checkstyle:check passes)
- [ ] Commit messages follow Conventional Commits
- [ ] Self-review completed
- [ ] Tests cover new/modified code
- [ ] All tests pass locally
- [ ] Filter ordering verified if the chain changed
- [ ] New routes classified (public / JWT / mixed) in application.yml

## Security Considerations

- [ ] No tokens or secrets logged
- [ ] New context headers added to HeaderSanitizationFilter.ALWAYS_STRIP
- [ ] Public paths added only via iqkv.gateway.public-paths
- [ ] Platform-mode guard behaviour unchanged (fail-open on transient outage)

## Additional Notes
```

#### Review Criteria

**Automated Checks (Must Pass):**

- ✅ All tests pass
- ✅ Checkstyle validation passes (when enabled)
- ✅ JaCoCo coverage meets the 80% rule (when enabled)
- ✅ ArchUnit `TechnicalStructureTest` passes
- ✅ Commit messages follow Conventional Commits
- ✅ No merge conflicts

**Manual Review Focus:**

```yaml
review_checklist:
    code_quality:
        - Constructor injection used (no Lombok, no @InjectMocks)
        - final on fields and parameters
        - Modern Java features used (records, var, switch expressions, pattern matching)
        - No wildcard imports, no unused imports
        - Filters remain non-blocking (no .block())

    routing_and_filters:
        - Filter order consistent with the canonical chain
        - Response headers set in beforeCommit hooks
        - New routes classified (public / JWT / mixed) in application.yml
        - RewritePath used for downstream /api-docs proxying

    security:
        - New context headers added to HeaderSanitizationFilter.ALWAYS_STRIP
        - Public paths added only via iqkv.gateway.public-paths
        - JWT claims read via JwtClaimNames constants
        - Platform-mode guard unchanged unless explicitly in scope

    testing:
        - AAA pattern in unit tests
        - @DisplayName on every test method
        - Edge cases and failure paths covered (missing claim, missing header)
        - MockServerWebExchange used for filter tests
```

## 🧪 Evaluation

How we judge whether an agent task in this repository is actually done. Evaluation is evidence-based — a claim without the command and its observed result is not a pass.

> This section starts minimal and grows with the repository. Add a gate only when a change type repeatedly slips through without it.

### Definition of done

A task is evaluated as done only when all of the following hold:

- Every gate required by the change type below has run and passed.
- The final report names the exact command(s) run and the observed result (pass/fail) — per AI Communication Standards.
- No required gate was skipped silently. A gate that could not run is reported as a gap, never as a pass.

### Required gates by change type

| Change type                                              | Required gates                                                                             |
| -------------------------------------------------------- | ------------------------------------------------------------------------------------------ |
| Any change                                               | `./mvnw -q compile`, then the narrowest targeted `./mvnw test -Dtest=ClassName`            |
| Filter or routing logic                                  | Unit tests (JUnit 5 + Mockito, AAA); a new non-trivial branch, loop or filter needs a test |
| Route, filter order or Gateway configuration             | Filter/route test, then full `./mvnw clean verify`                                         |
| Security (JWT validation, sanitization, header handling) | Security test, then full `./mvnw clean verify`                                             |
| Platform-mode guard or plan enforcement                  | Unit tests for both branches (match/mismatch, feature present/absent), then full verify    |
| Package/layer move, new package                          | ArchUnit `TechnicalStructureTest`, then full `./mvnw clean verify`                         |
| Dependency or build config                               | Full `./mvnw clean verify`                                                                 |
| Docs or `AGENTS.md` only                                 | No code gate — state that none applies                                                     |

### Ordering

Run the narrowest relevant gate first, then the full set for the change type. On the first failure, stop and report it — do not continue on an unproven base (see Execution Discipline).

## 🚀 CI/CD Pipeline

### GitHub Actions Workflow

The existing workflows in `.github/workflows/` handle:

- `check-commit-message.yml` — validates Conventional Commits format
- `check-pr-title.yml` — validates PR title format
- `check-markdown-links.yml` — validates links in markdown files
- `auto-approve-dependabot-pr.yml` — auto-approves Dependabot dependency updates
- `build-nodejs-project.yml` — Node.js build (git hooks, commit linting tooling)

**Recommended Java CI workflow** (add or update for the Maven build):

```yaml
name: CI

on:
    push:
        branches: [main, develop]
    pull_request:
        branches: [main, develop]

jobs:
    build-and-test:
        runs-on: ubuntu-latest

        steps:
            - uses: actions/checkout@v7

            - name: Set up JDK 25
              uses: actions/setup-java@v6
              with:
                  java-version: "25"
                  distribution: "temurin"
                  cache: "maven"

            - name: Build and Test
              run: ./mvnw clean verify -Dcheckstyle.skip=false -Djacoco.skip=false

            - name: Upload Coverage Report
              uses: codecov/codecov-action@v3
              with:
                  files: target/site/jacoco/jacoco.xml
```

`./mvnw clean verify` with `-Dcheckstyle.skip=false -Djacoco.skip=false` is the correct CI gate — style, tests, and coverage all enforced together.

## 🐳 Local Development Environment

### Docker Compose Stack

`compose.yaml` brings up the local supporting stack:

| Service    | Port         | Purpose                          |
| ---------- | ------------ | -------------------------------- |
| PostgreSQL | 5432         | Backing database for downstream  |
| RabbitMQ   | 5672 / 15672 | Messaging broker / management UI |
| MailHog    | 1025 / 8025  | Local SMTP / email UI            |
| Prometheus | 9090         | Metrics scrape / query           |
| Grafana    | 3000         | Dashboards (Prometheus source)   |

```bash
# Start supporting infrastructure only
docker compose -f compose.base.yaml up -d

# Start full stack including the app container
docker compose -f compose.container.yaml up -d

# Start default stack
docker compose up -d
```

### Running the Application Locally

```bash
# 1. Start supporting infrastructure
docker compose -f compose.base.yaml up -d

# 2. Copy and configure environment
cp .env.example .env.local
# Edit .env.local — IAM/Billing URIs, ROLLOUT_MODE, default tenant key, etc.

# 3. Run with the local profile (gateway on :8080, management on :8081)
./mvnw spring-boot:run -Dspring-boot.run.profiles=local -Plocal

# Gateway API: http://localhost:8080
# Swagger UI:  http://localhost:8080/swagger-ui.html
# Actuator:    http://localhost:8081/actuator/health
# Prometheus:  http://localhost:8081/actuator/prometheus
```

The `local` profile (`application-local.yml`) points IAM at `:8082`/`:8083` and Billing at `:8084` so platform services can run side by side with the gateway.

### Environment Variables Reference

Key variables — see `.env.example` for the full list:

```bash
# Server
SERVER_PORT=8080
MANAGEMENT_PORT=8081

# Platform mode (must match IAM and Billing)
ROLLOUT_MODE=MULTI_TENANT          # or SINGLE_TENANT

# Downstream services
IAM_SERVICE_URI=http://localhost:8080
IAM_JWKS_URI=http://localhost:8080/.well-known/jwks.json
IQKV_IAM_SERVICE_URL=http://localhost:8081
BILLING_SERVICE_URI=http://localhost:8081
BILLING_PLAN_REFRESH_INTERVAL=PT10M
AUDIT_SERVICE_URI=http://localhost:8086
CMS_SERVICE_URI=http://localhost:8085
CATALOG_SERVICE_URI=http://localhost:8088
AI_CHAT_SERVICE_URI=http://localhost:8087
SALESROOM_SERVICE_URI=http://localhost:8089

# Gateway behaviour
CORS_ALLOWED_ORIGINS=*
DEFAULT_TENANT_KEY=
IQKV_AUDIT_SOURCE=web-gateway
```

## 🎯 Agent Decision Framework

### User Confirmation Policy

**CRITICAL RULE: Always ask for user confirmation before applying changes.**

```yaml
before_making_changes:
    1. analyze: "Understand the request and identify required changes"
    2. explain: "Describe what changes will be made and why"
    3. assess_impact: "Evaluate impact, effort, and risk"
    4. present_options: "Offer alternatives if applicable"
    5. wait_for_approval: "STOP and wait for explicit user confirmation"
    6. apply_changes: "Only after user approves"
    7. verify: "Run tests and confirm changes work"

exceptions:
    - read_only_operations: "Reading files, searching, analyzing"
    - information_requests: "Answering questions, explaining concepts"
    - recommendations: "Suggesting approaches without implementing"

never_auto_apply:
    - code_changes: "Any modification to source files"
    - configuration_changes: "application.yml, pom.xml, etc."
    - dependency_updates: "Adding or updating dependencies"
    - routing_changes: "Route definitions and filter ordering"
    - security_changes: "SecurityConfig, sanitization list, JWT handling"
    - deletions: "Removing files or code"
```

### When to Intervene

**High Priority (Immediate — Still Requires Approval):**

- 🚨 Security vulnerabilities (header spoofing bypass, auth bypass, missing sanitization)
- 🔴 Build failures blocking development
- 💥 Critical bugs in the filter chain, routing, or platform-mode guard

**Medium Priority (Plan and Execute — Requires Approval):**

- 📉 Test coverage drop
- ❌ ArchUnit violations (architecture broken)
- 📦 Dependency updates needed

**Low Priority (Continuous Improvement — Requires Approval):**

- 📝 Missing route/API documentation
- ♻️ Refactoring opportunities
- 🧪 Test coverage improvements

### Decision Matrix

```yaml
impact_assessment:
    critical: "Auth bypass, header spoofing, platform-mode bypass"
    high: "Routing broken, context headers missing downstream"
    medium: "Non-critical route broken, degraded latency"
    low: "Internal improvement, no user-visible impact"

effort_estimation:
    small: "Single filter method or config property"
    medium: "New filter + wiring + tests"
    large: "New route group with auth classification and plan gating"
    xlarge: "Platform-wide change (rollout mode, trust model)"

risk_evaluation:
    low: "New filter in isolated order band, easy rollback"
    medium: "New route or plan-feature gate"
    high: "Filter order change, sanitization list change, SecurityConfig change"
    critical: "Trust-model change (what downstream may trust), tenant resolution change"
```

### Common Patterns and Solutions

**Pattern: Adding a new proxy route**

```
1. Add the route under spring.cloud.gateway.server.webflux.routes in application.yml
2. Classify auth: public (add path to iqkv.gateway.public-paths) or JWT (leave it out)
3. If OpenAPI docs are served, add a *-api-docs route with RewritePath → /api-docs
4. Register the downstream spec URL under springdoc.swagger-ui.urls
5. Add the service URI env var to .env.example
6. Run: ./mvnw test
7. Run: ./mvnw clean verify -Dcheckstyle.skip=false -Djacoco.skip=false
```

**Pattern: Adding a new GlobalFilter**

```
1. Create the filter in infrastructure/security (or the relevant package)
2. Implement GlobalFilter + Ordered
3. Choose an order value consistent with the canonical chain; document why if inserted
4. For a request mutation, use exchange.mutate().request(...).build()
5. For response headers, set them in a beforeCommit hook
6. Add a unit test using MockServerWebExchange + a terminal chain
7. Verify ArchUnit still passes: ./mvnw test -Dtest=TechnicalStructureTest
```

**Pattern: Adding a new context header**

```
1. Set it in the appropriate filter (usually JwtContextPropagationFilter or AuditContextFilter)
2. Add it to HeaderSanitizationFilter.ALWAYS_STRIP so clients cannot spoof it
3. Document it in docs/api/README.md and README.md downstream-headers tables
4. Add a unit test asserting it is stripped on inbound and set on outbound
```

---

This document reflects the actual implementation of `foundation-gateway-service`. Keep it updated when adding new routes or filters, changing the technology stack, or altering the gateway trust model.
