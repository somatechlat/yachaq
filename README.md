# YACHAQ Platform

Consent-first personal data sovereignty infrastructure.

YACHAQ lets people control who can access their data, for what purpose, and for how long. Users grant time-limited consent, earn compensation, and keep a verifiable audit trail. Data stays on user devices where possible.

> "Yachaq" comes from Quechua: "one who knows, one who learns, one who understands."

## Project Status

The backend and local stack run now. The human-facing app and control panel are planned, not built yet.

| Area | Status |
|------|--------|
| Spring API (consent, escrow, settlement, audit, attestation, disputes) | Runs locally. Security ownership checks are in place for audit, settlement, attestation, and dispute escrow actions. |
| Django control plane + MCP server | Runs locally at `/mcp` with 4 read tools and 10 passing tests. |
| Local infrastructure (PostgreSQL, Redis, Kafka, Neo4j) | Runs with one command and health checks. |
| React app and control panel | Planned. Stack and screen map are in `docs/08-product/YQ-PLAN-002_App-and-Control-Panel-Plan.md`. |
| Remaining backend gaps | Listed in [Roadmap](#roadmap). |

## Stack

| Layer | Technology |
|-------|------------|
| Core business API | Java 21, Spring Boot 3.4, Maven |
| Control plane and MCP | Python 3.12, Django 6.1, Python MCP SDK 2.x, Uvicorn |
| Database | PostgreSQL 16 |
| Cache / rate limit | Redis 7 |
| Events | Kafka 7.5 |
| Graph | Neo4j 5 |
| Planned UI | React 19, TypeScript, Vite, React Router, TanStack Query, Zustand, Tailwind CSS v4, shadcn/ui, Radix UI |
| Planned mobile | Capacitor (Android / iOS) from the same React codebase |
| Planned desktop | Tauri 2 (Windows / macOS / Linux) from the same React codebase |
| Planned web | Same Vite build with PWA support |

Spring API is the source of truth for consent, escrow, settlement, audit, and attestation rules. Django hosts the control plane and MCP server. Django tools call the Spring API; they do not write to the Spring database.

## Architecture

```
MCP clients / AI agents          React app + control panel (planned)
          |                                  |
          | HTTP Streamable MCP              | REST + JWT
          v                                  v
Django control plane :55081          Spring API :55080
  /healthz, /mcp                      /api/v1/*
          |                                  |
          +-------- HTTPS + JWT -------------+
                                             |
                  PostgreSQL :55432, Redis :55379,
                  Kafka :55092, Neo4j :55474 / 55687
```

## Quick Start

Prerequisites: Docker and Docker Compose.

```bash
git clone https://github.com/somatechlat/yachaq.git
cd yachaq
./yachaq-platform/scripts/dev-up.sh
```

The script builds the API and control plane images, starts every service, and waits until all health checks pass.

| Service | URL / Port | Health |
|---------|------------|--------|
| Spring API | http://localhost:55080 | `GET /api/v1/health` |
| Django control plane | http://localhost:55081 | `GET /healthz` |
| MCP server | http://localhost:55081/mcp | MCP client handshake |
| PostgreSQL | localhost:55432 | user/password/db: `yachaq` / `yachaq` / `yachaq` |
| Redis | localhost:55379 | `redis-cli ping` |
| Kafka | localhost:55092 | broker API versions check |
| Neo4j | http://localhost:55474 | Bolt port `55687`, login `neo4j` / `yachaq123` |

The values in `docker-compose.yml` are for local development only. Do not use them in production.

Stop the stack:

```bash
cd yachaq-platform
docker compose down
```

## MCP Server

The Django control plane exposes an MCP server over Streamable HTTP at `http://localhost:55081/mcp`. The repository client config is `.mcp.json`.

| Tool | Arguments | Calls |
|------|-----------|-------|
| `platform_health` | none | `GET /api/v1/health` |
| `list_audit_receipts` | `access_token`, `page`, `size` | `GET /api/v1/audit/receipts` |
| `get_wallet_balance` | `access_token` | `GET /api/v1/wallet/balance` |
| `get_attestation_status` | `device_id`, `access_token` | `GET /api/v1/attestation/device/{id}/status` |

Rules:

1. Read tools take the caller JWT as `access_token` and forward it to the Spring API.
2. Tokens are not logged, cached on disk, or returned in tool output.
3. Tools do not write to the database directly.
4. Write tools will be added only after the matching Spring endpoint checks JWT ownership.

## Configuration

Required secrets have no default value. Startup fails when they are missing.

| Variable | Service | Purpose |
|----------|---------|---------|
| `JWT_SECRET` | Spring API | Signs access tokens. Minimum 32 characters. |
| `ENCRYPTION_ROOT_KEY` | Spring API | Root key for data encryption. |
| `QUERY_SIGNING_KEY` | Spring API | Signs query plans. |
| `DJANGO_SECRET_KEY` | Django control | Django secret key. |
| `DB_HOST`, `DB_PORT`, `DB_USERNAME`, `DB_PASSWORD` | Both | PostgreSQL connection. Defaults target localhost port 55432. |
| `REDIS_HOST`, `REDIS_PORT` | Spring API | Redis connection. |
| `KAFKA_SERVERS` | Spring API | Kafka bootstrap servers. |
| `SERVER_PORT` | Spring API | HTTP port. Default 55080. |
| `CONTROL_DB_NAME` | Django control | Control database name. Default `yachaq_control`. |
| `YACHAQ_API_URL` | Django control | Spring API base URL used by MCP tools. |
| `DJANGO_ALLOWED_HOSTS` | Django control | Comma-separated allowed hosts. |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | Spring API | Google OAuth ID token verification. |
| `APPLE_CLIENT_ID`, `APPLE_CLIENT_SECRET` | Spring API | Apple OAuth ID token verification. |
| `PLAY_INTEGRITY_JWKS_URI`, `PLAY_INTEGRITY_AUDIENCE` | Spring API | Play Integrity verification. Verification fails closed when unset. |

## Security Model

- **Deny by default:** every API endpoint requires a valid access token, except health, info, docs, and auth entry points.
- **Identity from JWT only:** the JWT subject is the Data Subject identity. Body fields such as `X-DS-ID` are not trusted.
- **Ownership checks:** a second Data Subject gets HTTP 403 on another user's audit, settlement, attestation, and dispute escrow resources.
- **Dispute escrow:** `holdEscrow` and `resolveDispute` require ownership of the consent contract before any escrow lock, release, or refund.
- **Fail closed:** missing encryption, signing, MCP, or vault keys stop the service. Missing attestation config fails verification.
- **MCP isolation:** MCP tools forward the caller token to the Spring API. They do not bypass ownership rules.
- **Audit:** audit receipts are append-only with hash chains and Merkle proofs.

## Repository Layout

```
yachaq/
├── README.md
├── AGENTS.md                    # agent and contributor guide
├── .mcp.json                    # MCP client config for the local control plane
├── docs/                        # ISO-style documentation, product plan, RFP package
└── yachaq-platform/
    ├── docker-compose.yml       # PostgreSQL, Redis, Kafka, Neo4j, API, control
    ├── Dockerfile.api           # Spring API image
    ├── scripts/dev-up.sh        # one-command local stack start
    ├── yachaq-core/             # domain entities, repositories, Flyway migrations
    ├── yachaq-api/              # REST API, GraphQL, services, security, tests
    ├── yachaq-control/          # Django control plane + MCP server + tests
    ├── yachaq-node/             # on-device services (offline queue, local vault)
    ├── yachaq-sdk/              # Java and TypeScript SDK clients
    └── yachaq-*/                # additional Maven modules (mostly POM-only today)
```

Active code lives in `yachaq-core`, `yachaq-api`, `yachaq-node`, `yachaq-control`, and `yachaq-sdk`. The other Maven modules (`yachaq-audit`, `yachaq-consent`, `yachaq-financial`, `yachaq-query`, `yachaq-screening`, `yachaq-privacy`, `yachaq-verification`, `yachaq-fraud`, `yachaq-graph`, `yachaq-cleanroom`, `yachaq-market`, `yachaq-iot`, `yachaq-gateway`) currently contain no source code.

## Testing

Spring tests use real PostgreSQL, Redis, Kafka, and Neo4j from the local stack.

```bash
cd yachaq-platform
mvn -pl yachaq-api -am -Dtest=DisputeResolutionPropertyTest,OwnershipIntegrationTest,ApiIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Django MCP and control plane tests need the stack running:

```bash
docker exec yachaq-control python manage.py test control
```

The 10 tests cover:

- MCP tool HTTP forwarding, headers, paging, URL encoding, and missing-token errors.
- MCP `initialize`, `tools/list`, and `tools/call` over the mounted `/mcp` endpoint.
- Live Spring API health through the MCP `platform_health` tool.
- Invalid token rejection without token leakage.
- Django `/` and `/healthz` responses.

## Documentation

| Document | Description |
|----------|-------------|
| [Documentation Index](docs/README.md) | Full ISO-style document map |
| [Document Register](docs/00-document-control/YQ-DOC-000_Document-Register.md) | Versions, owners, status |
| [Requirements Catalog](docs/01-requirements/YQ-REQ-002_Requirements-Catalog.md) | EARS-style requirements |
| [SRS](docs/01-requirements/YQ-SRS-001_Software-Requirements-Specification.md) | Software requirements specification |
| [Architecture](docs/02-architecture/YQ-ARCH-001_Architecture-Description.md) | Architecture description |
| [Design](docs/03-design/YQ-SDD-001_Software-Design-Description.md) | Software design description |
| [Test Plan](docs/04-verification/YQ-TSTP-001_Test-Plan.md) | Verification approach |
| [Privacy and Compliance](docs/05-compliance/YQ-LEG-001_Privacy-and-Compliance.md) | Privacy and compliance |
| [App and Control Panel Plan](docs/08-product/YQ-PLAN-002_App-and-Control-Panel-Plan.md) | React stack, screens, MCP plan, phases |
| [RFP Package](docs/08-rfp/README.md) | Scope, architecture, security, delivery |

## Roadmap

### Current phase (done)

- [x] Local stack with one command and health checks for all 7 containers.
- [x] Spring API deny-by-default security and JWT-based ownership checks.
- [x] Persistent disputes and evidence with real escrow lock, release, and refund.
- [x] Django control plane and MCP server with 4 read tools and tests.
- [x] Product plan for React app and control panel.
- [x] ISO-style RFP document package.

### Phase 1 (next backend work)

- [ ] Bind `EscrowController` to the JWT subject instead of body identity fields.
- [ ] Bind GraphQL mutations to the JWT subject.
- [ ] Add settlements table and real settlement history/lookup.
- [ ] Replace remaining in-memory services with persistent storage.
- [ ] Add dispute file, read, and evidence HTTP endpoints.
- [ ] Add real FX rates in matching.
- [ ] Add entry points for `yachaq-node` and `yachaq-gateway`.

### Phase 2+ (human interfaces)

- [ ] React 19 + TypeScript app shell, auth, consent vault, earnings, audit timeline.
- [ ] Disputes, devices, settings, and offline queue screens.
- [ ] Control panel screens with role guards.
- [ ] Capacitor Android and iOS builds.
- [ ] Tauri 2 desktop builds.
- [ ] MCP write tools with scope and ownership tests.

## Contributing

1. Read `AGENTS.md` and `vibe_coding_rules.md`.
2. Keep changes small and use real implementations. No mocks, stubs, or fallback security paths.
3. Run the focused tests for the code you change.
4. Do not commit secrets or default keys.

## License

No license file is present in this repository yet.
