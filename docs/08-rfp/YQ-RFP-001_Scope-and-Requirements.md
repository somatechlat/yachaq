> **Document Control** · ID `YQ-RFP-001` · Version `1.0` · Status `Draft` · Owner `Yachaq Platform Engineering` · Approver `Head of Engineering` · Date `2026-12-29` · Standard `ISO/IEC/IEEE 29148` · Classification `Internal`

# YACHAQ RFP — Scope and Requirements

## 1. Scope

The supplier will deliver:

1. A single-codebase YACHAQ app for Data Subjects and requesters on web, Android, iOS, Windows, macOS, and Linux.
2. A control panel for support, finance, compliance, and admin roles.
3. A Django control plane with an MCP server for AI agent access.
4. Required Spring API fixes listed in `YQ-PLAN-002` section 8.

Out of scope for the first release: public blockchain deployment, production payment rails, and full production hosting.

## 2. Functional Requirements

| ID | Requirement |
|----|-------------|
| RFP-FR-01 | Users sign in with OAuth. The JWT subject is the only user identity. |
| RFP-FR-02 | Data Subjects view, grant, and revoke consent contracts with scope, purpose, duration, and compensation. |
| RFP-FR-03 | Data Subjects view balance, settlements, payout requests, and payout history. |
| RFP-FR-04 | Data Subjects view audit receipts and verify hash and Merkle proofs. |
| RFP-FR-05 | Data Subjects file disputes, add evidence, and see escrow hold and resolution state. |
| RFP-FR-06 | Data Subjects manage devices, attestation status, and re-attestation. |
| RFP-FR-07 | Requesters create requests, fund escrow, verify capsules, and view settlements. |
| RFP-FR-08 | Operators use the control panel with role-based access and audit recording. |
| RFP-FR-09 | One command starts PostgreSQL, Redis, Kafka, Neo4j, Spring API, and Django, and all report healthy. |
| RFP-FR-10 | MCP clients list and call tools at `/mcp`. Read tools forward the caller JWT to the Spring API. |

## 3. Constraints

| ID | Constraint |
|----|------------|
| RFP-C-01 | No mock, fake, or fallback security path in shipped code. |
| RFP-C-02 | No second source of truth for consent, escrow, settlement, or audit data. |
| RFP-C-03 | All cross-user access returns HTTP 403. |
| RFP-C-04 | Secrets come from environment or secret storage. No default secret keys. |
| RFP-C-05 | All API traffic uses TLS outside local development. |

## 4. Non-Functional Requirements

| ID | Requirement |
|----|-------------|
| RFP-NFR-01 | Local stack becomes healthy in one command on a clean machine with Docker. |
| RFP-NFR-02 | Mobile and desktop shells share at least 90% of UI code with the web build. |
| RFP-NFR-03 | Phone build runs on Android 10+ and iOS 16+. |
| RFP-NFR-04 | Control panel is usable on desktop and tablet widths. |
| RFP-NFR-05 | Audit verification and ownership tests run against real PostgreSQL. |
