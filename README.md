# Template Service (Spring Boot 4.2 + Java 27)

A production-ready Spring Boot microservice template pre-configured with JWT security & RBAC, canonical exception handling, MongoDB declarative indexing, static OpenAPI 3.1 contracts, Dual Bruno API collections, multi-agent engineering governance (`.agents/` & `AGENTS.md`), CI/CD workflows (`.github/`), and modular Docker/OpenBao/Prometheus/Grafana deployment orchestration (`deploy/`).

## Tech Stack

- **Java 27** (Gradle Toolchain) & **Spring Boot 4.2.1** (Gradle 9.9.4)
- **Database**: MongoDB 7.0+ with Spring Data auditing (`BaseEntity`), Crockford Base32 ID generation (`@Base32IdGen`), and YAML-driven index management (`src/main/resources/config/index-config.yml`)
- **Security**: Stateless HS256 JWT authentication, versioned token revocation, vertical RBAC (`APP_USER`, `APP_MANAGER`, `APP_ADMIN`, `SUPER_USER`), BCrypt-12 password hashing, single-use hashed password reset tokens, and Caffeine-backed per-IP auth rate limiting
- **Exception Handling**: Sealed `ServiceException` hierarchy (`AppException` / `ServerException`), centralized `ExceptionAdvice`, canonical `ErrorType` enum, and externalized messages (`src/main/resources/messages/message.yml`)
- **Observability & Secrets**: Spring Boot Actuator (`/actuator/health`, `/actuator/info`, `/actuator/prometheus`), Micrometer Prometheus registry, Grafana dashboards, and Spring Cloud Vault (OpenBao AppRole)
- **API Docs & Regression**: Static OpenAPI 3.1 JSON (`src/main/resources/api-docs/*.json`), Swagger UI (dev-only), and Dual Bruno collections (`bruno/raw-requests/` & `bruno/regression-test/`)
- **Code Quality**: Spotless (`google-java-format` 2.0.0 AOSP, 120 cols), JaCoCo (`>= 95%` line coverage CI gate), and JetBrains Qodana (`qodana.yaml`)

## Package Layout (`com.example.app`)

```text
src/main/java/com/example/app/
├── TemplateServiceApplication.java
├── application/
│   ├── controller/     # IdentityController, AccountController
│   └── service/        # IdentityService, AccountService, UserDetailService + impl/ & mapper/
├── common/
│   ├── cache/          # CacheSpec (Caffeine bounded caches)
│   ├── config/         # CacheConfig, DefaultMapperConfig, MongoAuditConfig, OpenApiConfig
│   ├── constant/       # IndexOption
│   ├── identifier/     # @Base32IdGen, @Identifier, Base32IdGenListener, MongoBase32IdGen
│   ├── mapper/         # BaseMapper, MapperFactory, MapperType
│   ├── model/          # BaseEntity
│   ├── mongo/          # MongoIndexInitializer
│   └── props/          # DefaultUserProps, MongoIndexProps
├── exception/
│   ├── ServiceException.java, AppException.java, ServerException.java, ExceptionAdvice.java
│   ├── config/         # MessageConfig
│   ├── constant/       # ErrorType
│   └── model/          # AppErrorModel, ServerErrorModel
└── security/
    ├── UserInitializer.java
    ├── config/         # AuthConfig, IdentityConfig, JwtConfigInit, JwtProperties
    ├── constant/       # RoleType, TokenType
    ├── filter/         # AuthRateLimitFilter, JWTAuthFilter
    ├── helper/         # IdentityContextUtils, IdentityEmailHelper, IdentityPolicyValidator,
    │                   # JwtTokenHelper, RoleAuthorizationPolicy, SecurityErrorResponseWriter, VersionedUserDetails
    ├── model/          # entity/, request/, response/
    └── repository/     # IdentityRepository, AccountRepository, PasswordResetTokenRepository
```

## Quick Start

### Run Formatting, Tests & 95% Coverage Gate

```bash
./gradlew spotlessCheck test jacocoTestReport jacocoTestCoverageVerification
```

### Run Locally (Dev Profile)

```bash
./gradlew bootRun --args='--spring.profiles.active=dev'
```

### Modular Docker Deployment (`./deploy.sh`)

```bash
# Preview deployment plan
./deploy.sh --dev --all --dry-run

# Generate strong environment secrets (mode 600, gitignored)
./deploy.sh init-env --dev

# Deploy full stack (OpenBao, MongoDB, API, Prometheus, Grafana)
./deploy.sh --dev --all
```

See [deploy/README.md](./deploy/README.md) for full deployment documentation and [AGENTS.md](./AGENTS.md) for engineering standards and multi-agent workflows.
