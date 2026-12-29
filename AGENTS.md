# YACHAQ Agent Guide

## Local stack

Start everything with one command:

```bash
./yachaq-platform/scripts/dev-up.sh
```

Endpoints:

- Spring API: `http://localhost:55080` (health: `/api/v1/health`)
- Django control plane: `http://localhost:55081` (health: `/healthz`)
- MCP server: `http://localhost:55081/mcp`
- PostgreSQL: `localhost:55432` (`yachaq` / `yachaq`)
- Redis: `localhost:55379`
- Kafka: `localhost:55092`
- Neo4j: `http://localhost:55474`

## MCP

The Django control plane runs an MCP server with Streamable HTTP at `/mcp`.
Tools call the Spring API with the caller's JWT and never write to the Spring
database directly. See `docs/08-product/YQ-PLAN-002_App-and-Control-Panel-Plan.md`.

The repository MCP client config is `.mcp.json`.

## Tests

Focused Spring tests:

```bash
cd yachaq-platform
mvn -pl yachaq-api -am -Dtest=DisputeResolutionPropertyTest,OwnershipIntegrationTest,ApiIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Django checks and MCP tests (run against the local stack):

```bash
cd yachaq-platform/yachaq-control
python manage.py check
python manage.py test control
```

## Rules

- Prefer real implementations. No mocks, stubs, placeholders, or fake fallbacks.
- JWT subject is the only identity for Data Subject actions.
- Never add default values for required secret keys.
- Do not commit or push unless the user asks.
- Keep consent, escrow, settlement, audit, and attestation rules in the Spring API.
- Put new UI code in one React 19 + TypeScript codebase (Vite, Capacitor, Tauri) when phase 2 starts. All interfaces are TypeScript. Django is only for the MCP/control plane.
