> **Document Control** · ID `YQ-RFP-002` · Version `1.0` · Status `Draft` · Owner `Yachaq Platform Engineering` · Approver `Head of Engineering` · Date `2026-12-29` · Standard `ISO/IEC/IEEE 42010` · Classification `Internal`

# YACHAQ RFP — Architecture and Stack

## 1. Target Architecture

```
Phone app (Capacitor)  Desktop app (Tauri)  Browser (PWA)
                 \            |            /
                  React 19 + TypeScript UI
                           |
                     Spring API :55080
                           |
        PostgreSQL :55432, Redis :55379, Kafka :55092, Neo4j :55474
                           ^
                           | HTTP + JWT
                  Django control :55081
                    - /healthz
                    - /mcp (MCP server)
                           ^
                     AI agents / MCP clients
```

## 2. Required Stack

| Component | Requirement |
|-----------|-------------|
| UI | React 19, TypeScript (strict), Vite. |
| Routing/state | React Router, TanStack Query (server state), Zustand (local state). |
| Forms/validation | React Hook Form + Zod. |
| Styles/components | Tailwind CSS v4, shadcn/ui, Radix UI, lucide-react. |
| Tables/charts/text | TanStack Table, Recharts, i18next + react-i18next. |
| Tests | Vitest, Testing Library, Playwright. |
| PWA/offline | `vite-plugin-pwa`, TanStack Query persistence, Dexie (IndexedDB). |
| Mobile shell | Capacitor. Native bridges for secure storage, push, camera, Play Integrity, DeviceCheck. |
| Desktop shell | Tauri 2. OS keychain and local vault access. |
| Control panel | Same React app, `/admin/*` route tree and role guard. |
| Workspace | pnpm workspace: `apps/app`, `packages/ui`, `packages/api`, `packages/auth`, `packages/offline`, `packages/platform`. |
| Control plane | Django 6.x, Python 3.12, Uvicorn. |
| MCP server | Python MCP SDK 2.x (`MCPServer`), Streamable HTTP at `/mcp`. |
| Core API | Spring Boot 3.4, Java 21. Keep existing domain rules. |
| Data stores | PostgreSQL 16, Redis 7, Kafka 7.5, Neo4j 5. |

Next.js is not used for the app because phone and desktop shells need a static build. Electron is acceptable only with a written reason. Tauri is the default desktop shell. All screens call the typed API package; no screen calls `fetch` directly.

## 3. Repository Layout (Target)

```
yachaq/
├── docs/08-product/       # product plan
├── docs/08-rfp/           # this RFP package
├── yachaq-platform/       # Spring API, core, node, SDK, compose
│   └── yachaq-control/    # Django control plane + MCP server
└── yachaq-app/            # React 19 + TypeScript app, Capacitor, Tauri (phase 2)
```

## 4. Interfaces

| Interface | Contract |
|-----------|----------|
| App to Spring API | REST `/api/v1/*` with Bearer JWT from the auth flow. |
| Control panel to Spring API | REST `/api/v1/*` with operator JWT and scopes. |
| MCP client to Django | Streamable HTTP JSON-RPC at `/mcp`. |
| MCP tool to Spring API | HTTP with caller `access_token` forwarded as Bearer token. |
| Local stack | `yachaq-platform/scripts/dev-up.sh` starts every service and waits for health. |

## 5. Ports

| Service | Port |
|---------|------|
| Spring API | 55080 |
| Django control + MCP | 55081 |
| PostgreSQL | 55432 |
| Redis | 55379 |
| Kafka | 55092 |
| Neo4j HTTP / Bolt | 55474 / 55687 |
