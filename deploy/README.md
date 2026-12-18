# Continuous Deployment (CD) & Infrastructure Architecture

This directory contains the modular Docker Compose orchestrations, Prometheus/Grafana observability provisioning, and deployment CLI helper for **Template Service**.

---

## 1. Directory Structure

```text
deploy/
├── .env.example                         # Sample production & dev environment configuration
├── README.md                            # Deployment & observability runbook
├── compose-vault.yml                    # OpenBao secrets server + Web UI (Raft storage, localhost UI)
├── compose-app.yml                      # Spring Boot 4.2 API (versioned image, healthcheck, log rotation)
├── compose-mongo.yml                    # MongoDB 8.2 database service (healthcheck, limits, log rotation)
├── compose-prometheus.yml               # Prometheus TSDB monitoring service
├── compose-grafana.yml                  # Grafana visualization dashboards service
├── deploy.sh                            # Production-grade modular deployment & SemVer CLI
├── vault/
│   └── openbao.hcl                      # OpenBao Raft + Web UI listener configuration
├── lib/
│   └── version.sh                       # Portable SemVer & SNAPSHOT lifecycle library
├── prometheus/
│   └── prometheus.yml                   # Scrape configuration (container & host targets)
└── grafana/
    ├── provisioning/
    │   ├── datasources/
    │   │   └── datasources.yml          # Pre-configured Prometheus datasource (UID: Prometheus)
    │   └── dashboards/
    │       └── dashboards.yml           # Pre-configured dashboard provider
    └── dashboards/
        └── spring-boot-overview.json    # Pre-built Spring Boot Golden Signals dashboard
```

---

## 2. Service Matrix & Integration Architecture

Services communicate strictly across segmented external Docker networks (`template-edge-net`, internal `template-db-net`, internal `template-monitoring-net`, and internal `template-vault-net`), isolating database, secrets, and monitoring traffic from external ingress.

| Service | Compose File | Container Name | Port Mapping | Networks | Role |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **OpenBao (Vault UI)** | `compose-vault.yml` | `template-openbao` | `127.0.0.1:8200:8200` | `template-edge-net`, `template-vault-net` | Secrets store (`kv-v2`), Web UI (`/ui/`), AppRole & `userpass` auth |
| **MongoDB** | `compose-mongo.yml` | `template-mongodb` | internal (`27017`) | `template-db-net` | Primary document store |
| **Spring Boot API** | `compose-app.yml` | `template-service` | `127.0.0.1:8081:8081` (+ `8082` dev) | `template-edge-net`, `template-db-net`, `template-monitoring-net`, `template-vault-net` | Backend REST API, Spring Cloud Vault client & Actuator metrics |
| **Prometheus** | `compose-prometheus.yml` | `prometheus` | `127.0.0.1:9090:9090` | `template-edge-net`, `template-monitoring-net` | Scrapes `/actuator/prometheus` every 5s |
| **Grafana** | `compose-grafana.yml` | `grafana` | `127.0.0.1:3000:3000` | `template-edge-net`, `template-monitoring-net` | Visualizes Golden Signals & JVM metrics (`admin0001`) |

### Architectural Flow Diagram

```mermaid
flowchart TD
    subgraph Host["Host Machine / Docker Engine"]
        Vault["OpenBao 2.7.3 + Web UI\n(template-openbao:8200)"]
        Mongo["MongoDB 8.2\n(template-mongodb:27017)"]
        App["Spring Boot 4.2 API\n(template-service:8081)\n/actuator/prometheus"]
        Prom["Prometheus TSDB\n(prometheus:9090)"]
        Grafana["Grafana 13.4.0\n(grafana:3000)"]

        App -- "AppRole + KV v2 (template-vault-net)" --> Vault
        App -- "MongoDB Wire Protocol (template-db-net)" --> Mongo
        Prom -- "Scrapes :8082/actuator/prometheus" --> App
        Grafana -- "PromQL queries http://prometheus:9090" --> Prom

        HostApp["Spring Boot (Host bootRun)\n(host.docker.internal:8081)"]
        Prom -. "Fallback scrape for local dev" .-> HostApp
    end

    User["Engineer / Operator"] -- "HTTP 8200/ui/ (admin0001)" --> Vault
    User -- "HTTP 3000 (admin0001)" --> Grafana
    User -- "HTTP 9090 (Query & Targets)" --> Prom
    User -- "HTTP 8081 (REST / OpenAPI)" --> App
```

---

## 3. Prometheus & Grafana Configuration

### 3.1 Prometheus Scrape Configuration (`deploy/prometheus/prometheus.yml`)

Prometheus monitors the API across both containerized and host-local workflows:
1. **Containerized Mode**: Scrapes `template-service:8082` over `template-monitoring-net`.
2. **Host Local Mode**: Scrapes `host.docker.internal:8081` when running `./gradlew bootRun` locally.

### 3.2 Grafana Provisioning (`deploy/grafana/`)
- **Datasource** (`provisioning/datasources/datasources.yml`): Auto-provisions Prometheus (`UID: Prometheus`, `http://prometheus:9090`, `editable: false`).
- **Curated Dashboard** (`dashboards/spring-boot-overview.json`): Tracks application uptime, HTTP Golden Signals (RPS, `4xx`/`5xx` error rates, `p50`/`p95`/`p99` latency), JVM heap/non-heap/GC/threads, and CPU utilization.

---

## 4. Production-Grade Deployment CLI (`deploy.sh`)

Run via `./deploy.sh` (root convenience symlink) or `./deploy/deploy.sh`.

### 4.1 Profile Policies & SemVer / SNAPSHOT Lifecycle

| Profile | Version Behavior (`build.gradle` & Docker tag) | Test Policy | Secret Policy |
| :--- | :--- | :--- | :--- |
| **`--dev`** | Produces a **`-SNAPSHOT`** build and **does not bump** the version by default. In an interactive terminal, prompts with an option to keep current SNAPSHOT (default) or bump `--patch`/`--minor`/`--major`/custom SNAPSHOT and update `build.gradle`. Use `--yes` in CI/non-interactive runs. | **Full Gate**: runs `./gradlew spotlessCheck test jacocoTestReport jacocoTestCoverageVerification` (95% gate) + `./regression.sh deploy` | Dev defaults allowed |
| **`--prod`** | Converts `X.Y.Z-SNAPSHOT` to a release version `X.Y.Z` (or applies `--patch`, `--minor`, `--major`, `--set-version X.Y.Z`), updates `build.gradle`, tags `template-service:<version>` + `:latest`, and supports `--next-snapshot` to prepare the next dev cycle. | **Skipped** (fast production release) | **Enforced**: rejects weak/default `JWT_SECRET`, `MONGO_ROOT_PASSWORD`, `GF_ADMIN_PASSWORD` (override locally with `--allow-default-secrets`) |

### 4.2 Pod Selection (One, Selected, or All Pods)

Select individual containers cleanly via dedicated flags (`--vault`, `--mongo`, `--app`, `--prometheus`, `--grafana`), `--all` for full stack setup from scratch, `--pod/--pods/--services`, or `--select` (interactive picker):

- **Single container flags**: `--vault` (`--openbao`), `--mongo`, `--app`, `--prometheus`, `--grafana` (plus `--no-vault` to opt out even if OpenBao is running)
- **Group aliases**: `core` (`mongo,app`), `monitoring` (`prometheus,grafana`), `all` (`vault,mongo,app,prometheus,grafana`)
- **OpenBao-first secret lifecycle**:
  - When `--vault` / `--all` is passed OR `template-openbao` is already running: `deploy.sh` ensures `template-openbao` starts first, initializes/unseals Raft storage (saving unseal keys, root token, and `admin0001` Web UI password to gitignored mode-600 `deploy/.vault.<profile>.keys`), generates random strong credentials when paths are absent (`secret/infra/mongo`, `secret/infra/grafana`, `secret/template-service/<profile>`), pulls credentials for MongoDB/Grafana, and mints fresh AppRole (`VAULT_ROLE_ID` / `VAULT_SECRET_ID`) credentials so `template-service` reads secrets directly from OpenBao without injecting plaintext app secrets into container env.
- **Rollback safety**: Before rebuilding `app`, the running API image is tagged `template-service:rollback`. If `/actuator/health` fails readiness within `--timeout` (default `90s`), `deploy.sh` prints container logs and automatically restores the previous API container (disable with `--no-rollback`).

### 4.3 Environment Configuration & Credentials

Loaded in priority order from `.env.<profile>` then `.env` (working directory, `deploy/`, or repo root) or exported environment variables:

| Variable | Description | Default Value |
| :--- | :--- | :--- |
| `APP_IMAGE` / `APP_PORT` | Container image name and host HTTP port | `template-service` / `8081` |
| `MONGO_ROOT_USER` / `MONGO_ROOT_PASSWORD` | MongoDB root credentials (non-default strong secret required in `--prod`) | `admin0001` / generated in `.env.<profile>` |
| `SPRING_MONGODB_URI` | MongoDB connection string | `mongodb://${MONGO_APP_USER}:${MONGO_APP_PASSWORD}@template-mongodb:27017/template?authSource=template` |
| `GF_ADMIN_USER` / `GF_ADMIN_PASSWORD` | Grafana admin credentials (non-default strong secret required in `--prod`) | `admin0001` / generated in `.env.<profile>` |
| `DEFAULT_ADMIN_USERNAME` / `DEFAULT_ADMIN_PASSWORD` | Dev-only API super-user (`DEFAULT_ADMIN_ENABLED=false` in `--prod`) | `admin0001` / generated in `.env.dev` |
| `JWT_SECRET` | Base64 HS256 signing secret (`>= 32` chars; required in `--prod`) | Ephemeral random Base64 via `openssl` (dev only) |
| `SPRING_PROFILES_ACTIVE` | Active Spring profile (`dev` or `prod`) | Set automatically by `--dev` / `--prod` |

### 4.4 CLI Quick Reference

```bash
# Generate strong production secrets (git-ignored deploy/.env.prod, mode 600)
./deploy.sh init-env --prod

# Inspect current build.gradle version & SemVer previews
./deploy.sh version

# Full from-scratch stack with OpenBao (Web UI: http://127.0.0.1:8200/ui/, user: admin0001)
./deploy.sh --dev --all                           # Setup ALL 5 containers + generate random Vault secrets + full tests
./deploy.sh --dev --vault                         # Deploy/unseal OpenBao only & seed/pull KV secrets
./deploy.sh --dev --vault --mongo --app           # Deploy OpenBao + MongoDB + API using Vault secrets
./deploy.sh --dev                                 # Dev SNAPSHOT build (pulls from OpenBao if running, else .env.dev)
./deploy.sh --dev --yes --patch --pods core       # Non-interactive dev patch deploy of mongo & app + tests

# Production deploys (release SemVer, tests skipped, single/selected/all pods)
./deploy.sh --prod --all                          # Full prod setup from scratch with OpenBao random secrets
./deploy.sh --prod --patch --app                  # Patch release + rolling update ONLY app pod
./deploy.sh --prod --minor --mongo --app          # Minor release + deploy mongo & app pods
./deploy.sh --prod --major --all --next-snapshot  # Major release all pods + advance build.gradle to next SNAPSHOT
./deploy.sh --prod --patch --dry-run              # Preview version & pod execution plan safely

# Modular lifecycle commands
./deploy.sh sync-mongo-auth --dev                 # Sync existing template-mongodb_data credentials (keep data)
./deploy.sh up --dev --mongo --app --build        # Start selected pods
./deploy.sh restart --dev --app --build           # Force recreate API pod only
./deploy.sh status                                # Container health, ports, and active version
./deploy.sh logs app                              # Follow Spring Boot logs
./deploy.sh down --monitoring                     # Stop Prometheus & Grafana only
./deploy.sh down --all --dev -v                   # Tear down full stack and purge volumes + .vault.*.keys
```

---

## 5. Direct Docker Compose Usage

```bash
# OpenBao secrets store + UI only
docker compose -f deploy/compose-vault.yml up -d

# MongoDB only
docker compose -f deploy/compose-mongo.yml up -d

# Spring Boot API only
docker compose -f deploy/compose-app.yml up -d --build

# Monitoring stack only (Prometheus + Grafana)
docker compose -f deploy/compose-prometheus.yml -f deploy/compose-grafana.yml up -d

# Full stack
docker compose \
  -f deploy/compose-vault.yml \
  -f deploy/compose-mongo.yml \
  -f deploy/compose-app.yml \
  -f deploy/compose-prometheus.yml \
  -f deploy/compose-grafana.yml \
  up -d --build
```
```
