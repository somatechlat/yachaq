> **Document Control** · ID `YQ-RFP-004` · Version `1.0` · Status `Draft` · Owner `Yachaq Platform Engineering` · Approver `Head of Engineering` · Date `2026-12-29` · Standard `ISO/IEC/IEEE 12207` · Classification `Internal`

# YACHAQ RFP — Delivery, Quality, and Evaluation

## 1. Delivery Phases

| Phase | Content | Acceptance evidence |
|-------|---------|---------------------|
| 0 | Plan, RFP package, Django control plane, MCP server, one-command stack | `scripts/dev-up.sh` exits 0; all containers healthy; `/healthz` and `/mcp` respond. |
| 1 | Spring ownership and persistence fixes | Cross-DS 403 tests and settlement history tests pass. |
| 2 | React 19 app shell, auth, consent vault, earnings, audit | Web app runs against local stack. |
| 3 | Disputes, devices, settings, offline queue | End-to-end user flows pass. |
| 4 | Control panel screens and role guards | Operator role tests pass. |
| 5 | Android, iOS, and desktop builds | Test builds install and sign in. |
| 6 | MCP write tools and RFP release package | Write tools enforce JWT ownership. |

## 2. Quality Gates

1. No mock, stub, fake fallback, or placeholder in delivered paths.
2. Build passes for Spring, Django, and the React TypeScript app.
3. Focused tests pass for changed logic against real PostgreSQL.
4. Security checks: missing token returns 401; wrong owner returns 403; secret env missing stops startup.
5. One-command local stack starts from clean Docker state and reports healthy.

## 3. Vendor Evaluation Criteria

| Criterion | Weight |
|-----------|--------|
| Security and ownership enforcement | 25% |
| Working local stack and reproducible build | 20% |
| App and control panel usability | 20% |
| Code quality and test evidence | 15% |
| MCP and agent integration | 10% |
| Delivery schedule and clarity | 10% |

## 4. Required Proposal Content

1. Team, roles, and availability.
2. Phase plan with dates and deliverables.
3. Stack confirmation or written deviation with reason.
4. Security approach for JWT, secure storage, and attestation.
5. Test evidence from a local run.
6. Price and payment milestones.
