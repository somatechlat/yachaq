> **Document Control** · ID `YQ-PLAN-002` · Version `1.0` · Status `Draft` · Owner `Yachaq Platform Engineering` · Approver `Head of Engineering` · Date `2026-12-29` · Standard `ISO/IEC/IEEE 12207` · Classification `Internal` · Related `YQ-ARCH-001`, `YQ-UJ-001`, `YQ-UJ-002`, `YQ-RFP-001`

# YACHAQ App and Control Panel Plan

## 1. Purpose

This plan defines the human-facing products for YACHAQ and the AI access layer:

1. The YACHAQ app for Data Subjects (DS) and requesters, on web, phone, and desktop.
2. The YACHAQ control panel for platform operators.
3. The Django control plane that hosts the MCP server and calls the Spring API.

The Spring API stays the source of truth for consent, escrow, settlement, audit, and attestation. The new products do not duplicate these rules.

## 2. Users and Roles

| Role | Main goals |
|------|------------|
| Data Subject (DS) | Control data access, see earnings, receive payouts, review audit trail, open disputes, manage devices. |
| Requester (VO/CR) | Create data requests, fund escrow, view matches, verify capsules, settle, handle disputes. |
| Support operator | Read audit receipts, help with disputes, check attestation, view settlements. |
| Finance operator | Review escrow, settlements, balances, and payouts. |
| Compliance auditor | Read append-only audit records and verification results. |
| Platform admin | Manage roles, scopes, policies, feature flags, and system health. |
| AI agent | Call MCP tools with a user or service token. Write actions require explicit scope. |

## 3. Stack Decision: One Codebase, All Platforms

| Layer | Choice | Reason |
|-------|--------|--------|
| Language | TypeScript (strict) | One language for all UI code. |
| UI library | React 19 | Stable, large ecosystem. |
| Build tool | Vite | Fast static single-page build for web, phone, and desktop shells. |
| Routing | React Router | Simple route map, works in all shells. |
| Server state | TanStack Query | Caching, retries, and offline persistence. |
| Local state | Zustand | Small and simple for session and UI state. |
| Forms | React Hook Form + Zod | Fast forms with one shared validation schema. |
| Styles | Tailwind CSS v4 | Shared design tokens for web, phone, and desktop. |
| Components | shadcn/ui + Radix UI | Accessible parts owned in the repo. |
| Tables/charts | TanStack Table + Recharts | Control panel lists and dashboard charts. |
| Text/icons | i18next + react-i18next, lucide-react | Translations and one icon set. |
| Tests | Vitest + Testing Library + Playwright | Unit and browser tests. |
| Web/PWA | Same Vite build + `vite-plugin-pwa` | Installable on phone home screen. |
| Android/iOS | Capacitor | Wraps the same React build. Native bridges: secure storage, push, camera, biometrics, attestation. |
| Desktop | Tauri 2 | Small binary, low memory, uses the OS web view and keychain. |
| Control panel | Same React app, `/admin/*` route tree and role guard | One build, no duplicate UI code. |
| Offline data | TanStack Query persistence + Dexie (IndexedDB) | Queue events and retry sync. |
| Package manager | pnpm workspace | One repo with shared packages. |
| AI/MCP layer | Django + Python MCP SDK 2.x | MCP server mounted at `/mcp`, tools call the Spring API with JWT. |
| Core business API | Spring Boot (keep) | Tested consent, escrow, settlement, audit, and attestation logic. |

Next.js is not used for the app. Phone and desktop shells need a static app. A separate Next.js site is only for public marketing and SEO later. Electron is not chosen first. It is stable, but each install carries a full browser runtime. Tauri is lighter for the same React UI.

## 4. User App Screen Map

| Area | Screens | Main functions |
|------|---------|----------------|
| Onboarding | Welcome, sign in, device enroll | OAuth sign-in, device key creation, attestation start, terms. |
| Home | Dashboard | Earnings summary, active consents, pending requests, alerts. |
| Consent vault | Consent list, consent detail, grant flow, revoke flow | Filter by status, inspect scope and purpose, set duration, revoke with reason. |
| Offers | Request invitations, request detail, accept/decline | Compare compensation, purpose, data fields, retention, and delivery mode. |
| Earnings | Balance, settlement list, payout request, payout history | View available/pending balance, request payout, track status. |
| Audit | Timeline, receipt detail, verify receipt, export bundle | Filter by event, verify hash and Merkle proof, export for disputes. |
| Disputes | Dispute list, file dispute, evidence, resolution detail | Add evidence, track deadline, see escrow hold and decision. |
| Devices | Device list, device detail, attestation status, re-attest | See trust level, refresh attestation, disable or replace device. |
| Privacy | Privacy settings, export data, delete data | Set retention choices and start erasure requests. |
| Offline | Queue status | Show queued events and retry state. |
| Settings | Profile, language, currency, security | Session and notification controls. |

Requester screens use the same shell: request creation, templates, escrow funding, capsule verification, matching results, clean-room status, settlements, disputes, and tier status.

## 5. Control Panel Dashboard Screen Map

| Screen | Main functions |
|--------|----------------|
| Overview | Service health, consent counts, active disputes, escrow totals, settlement totals, failed attestations. |
| Consents | Search and inspect contracts, revoke status, audit link. |
| Disputes | Dispute queue, evidence view, escrow hold/resolve with DS scope check. |
| Finance | Escrow accounts, settlements, balances, payout instructions, reconciliation. |
| Attestation | Device list, attestation history, trust levels, failure reasons. |
| Audit explorer | Receipt search, hash-chain verify, Merkle verify, anchor batches (admin scope). |
| Requesters | Vetting tier, restrictions, bonds, screening results. |
| Policies | Screening and privacy policy versions, read-only in phase 1. |
| Ops | Health of PostgreSQL, Redis, Kafka, Neo4j, API, control plane, MCP. |

## 6. Phone and Desktop Map

```
yachaq-app/  (pnpm workspace)
├── apps/app/            React 19 + TypeScript + Vite: user screens + /admin routes
├── packages/ui/         shared components and design tokens
├── packages/api/        typed client for the Spring API + JWT handling
├── packages/auth/       OAuth PKCE + secure token storage bridge
├── packages/offline/    IndexedDB queue (Dexie) + sync
├── packages/platform/   one interface with web, Capacitor, Tauri adapters
├── src-tauri/           Tauri 2 desktop shell
└── capacitor.config.ts  Android/iOS shell config
```

Build outputs from the same React source:

```
React 19 + TypeScript source
        |
        +--> Vite web build + PWA (vite-plugin-pwa)
        |        -> browser and phone home screen
        +--> Capacitor shell
        |        -> Android (Play Store) and iOS (App Store)
        |        -> native bridges: secure storage, camera, push, Play Integrity / DeviceCheck
        +--> Tauri 2 shell
                 -> Windows, macOS, Linux desktop
                 -> native keychain and local vault access
```

Shared logic lives in the workspace packages: API client, auth token store, offline queue, validation, and UI components. Platform bridges use one interface with three implementations (web, Capacitor, Tauri). All screens go through `packages/api`; no screen calls `fetch` directly.

Security rules for build outputs: TLS only in production, certificate pinning on mobile, tokens in OS secure storage (not localStorage), attestation required before device enrollment is marked trusted.

## 7. Django Control Plane and MCP Architecture

```
MCP client / AI agent
        |  HTTP Streamable MCP (JSON-RPC)
        v
Django control plane  (yachaq-control, port 55081)
  - /healthz
  - /mcp  -> MCP server (Python MCP SDK 2.x, MCPServer)
        |  HTTPS + Bearer JWT
        v
Spring API (port 55080)
  - /api/v1/audit/*
  - /api/v1/wallet/*
  - /api/v1/attestation/*
  - /api/v1/consent/*
  - /api/v1/settlement/*
        |
        v
PostgreSQL / Redis / Kafka / Neo4j
```

Rules for MCP:

1. MCP tools never write to the Spring database directly.
2. Read tools take the caller's JWT as `access_token`. The token is forwarded only to the Spring API.
3. Write tools are added only after the matching Spring endpoint exists and checks JWT ownership.
4. The token is never logged, cached on disk, or returned in tool output.
5. MCP transport is HTTP Streamable at `http://localhost:55081/mcp`.

Tools implemented now:

| Tool | Input | Action |
|------|-------|--------|
| `platform_health` | none | Calls `GET /api/v1/health`. |
| `list_audit_receipts` | `access_token`, `page`, `size` | Calls `GET /api/v1/audit/receipts`. |
| `get_wallet_balance` | `access_token` | Calls `GET /api/v1/wallet/balance`. |
| `get_attestation_status` | `device_id`, `access_token` | Calls `GET /api/v1/attestation/device/{id}/status`. |

Planned tools (blocked until the Spring endpoints exist): `list_consents`, `get_consent`, `list_disputes`, `file_dispute`, `hold_escrow`, `resolve_dispute`, `get_settlement_history`.

## 8. Backend Gaps to Close Before the App Is Complete

| Gap | Needed for |
|-----|------------|
| `EscrowController` takes `requesterId` and `dsId` from the body | Enforce JWT identity on all escrow actions. |
| GraphQL mutations take `dsId` from input | Bind mutations to the JWT subject. |
| In-memory services (`EscrowOrchestratorService`, `RequesterBondsService`, `ReputationAbuseService`, `PrivacyBudgetService`, `RendezvousService`, `RequestTemplateRepository`, `OnDeviceDataStoreService`) | Persistence across restarts. |
| Settlement history and consent lookup return empty/not found | Real settlement table and queries. |
| Hardcoded FX rates in `MatchingService` | Real FX source. |
| Dispute file/read/evidence HTTP endpoints missing | SDK and app dispute screens. |
| `yachaq-node` and `yachaq-gateway` have no main class | Standalone node and gateway deployment. |

## 9. Delivery Phases

| Phase | Deliverable | Exit check |
|-------|-------------|------------|
| 0 (this change) | Product plan, RFP package, Django control plane, MCP server, one-command local stack | `scripts/dev-up.sh` exits 0 and all services are healthy. |
| 1 | JWT fixes in Spring (escrow, GraphQL), settlement persistence, dispute file/evidence endpoints | Integration tests for cross-DS 403 and settlement history pass. |
| 2 | React 19 app shell + auth + consent vault + earnings + audit timeline | Web build runs locally against the stack. |
| 3 | Disputes, devices/attestation, settings, offline queue | End-to-end flow works on web. |
| 4 | Control panel screens and role guards | Admin and support flows work with audit scope checks. |
| 5 | Capacitor Android/iOS builds and Tauri desktop build | Signed test builds install and sign in. |
| 6 | MCP write tools with scope checks, RFP release package | Agent can run read tools; write tools pass ownership tests. |

## 10. Risks

| Risk | Control |
|------|---------|
| Two backends drift | Django has no business tables for consent, money, or audit. All calls go through the Spring API. |
| Token leakage through MCP | Token passed per call, never logged; HTTPS required outside localhost. |
| Mobile attestation spoofing | Play Integrity and DeviceCheck fail closed when not configured. |
| Desktop local vault exposure | OS keychain plus encrypted local storage; no plaintext cache. |
| Scope creep in phase 0 | Screens are mapped now, built in phases 2–4. |
