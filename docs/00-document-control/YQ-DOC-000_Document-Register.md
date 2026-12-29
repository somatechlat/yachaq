> **Document Control** · ID `YQ-DOC-000` · Version `1.0` · Status `Baselined` · Owner `Yachaq Platform Engineering` · Approver `Head of Engineering` · Date `2026-10-14` · Standard `ISO 9001` · Classification `Internal`

# Yachaq Platform — Document Register

Master index of controlled project documentation. Maintained under ISO 9001-style document
control. Any addition, rename, or status change to a document in `docs/` must be reflected
here.

## 1. Scope

This register governs all engineering documentation of the Yachaq Platform held in the
`docs/` tree of this repository. It does not cover generated artifacts (Javadoc, TypeDoc,
GraphQL schema) or source code, which are controlled by their own build/version system.

## 2. Controlled Documents

| ID | Title | Version | Status | Owner | Approver | File | Related |
|----|-------|---------|--------|-------|----------|------|---------|
| `YQ-DOC-000` | Document Register | 1.0 | Baselined | Platform Eng. | Head of Eng. | `00-document-control/YQ-DOC-000_Document-Register.md` | All |
| `YQ-SRS-001` | Software Requirements Specification | 1.0 | Baselined | Platform Eng. | Head of Eng. | `01-requirements/YQ-SRS-001_Software-Requirements-Specification.md` | YQ-REQ-002, YQ-ARCH-001, YQ-SDD-001 |
| `YQ-REQ-002` | Requirements Catalog (EARS) | 1.0 | Baselined | Platform Eng. | Head of Eng. | `01-requirements/YQ-REQ-002_Requirements-Catalog.md` | YQ-SRS-001, YQ-SDD-001, YQ-PLAN-001 |
| `YQ-ARCH-001` | Architecture Description | 1.0 | Draft | Platform Eng. | Head of Eng. | `02-architecture/YQ-ARCH-001_Architecture-Description.md` | YQ-SRS-001, YQ-SDD-001, YQ-ADR-001 |
| `YQ-ADR-001` | Architecture Decision Record | 1.0 | Baselined | Platform Eng. | Head of Eng. | `02-architecture/YQ-ADR-001_Architecture-Decision-Record.md` | YQ-ARCH-001 |
| `YQ-DATA-001` | Data Orchestration Architecture | 1.0 | Baselined | Platform Eng. | Head of Eng. | `02-architecture/YQ-DATA-001_Data-Orchestration-Architecture.md` | YQ-ARCH-001, YQ-SDD-001 |
| `YQ-DIAG-001` | Architecture Diagrams | 1.0 | Baselined | Platform Eng. | Head of Eng. | `02-architecture/YQ-DIAG-001_Architecture-Diagrams.md` | YQ-ARCH-001 |
| `YQ-SDD-001` | Software Design Description | 1.0 | Baselined | Platform Eng. | Head of Eng. | `03-design/YQ-SDD-001_Software-Design-Description.md` | YQ-SRS-001, YQ-ARCH-001, YQ-REQ-002 |
| `YQ-TSTP-001` | Test Plan | 1.0 | Baselined | Platform Eng. | Head of Eng. | `04-verification/YQ-TSTP-001_Test-Plan.md` | YQ-SRS-001, YQ-RB-001 |
| `YQ-RB-001` | Reproducible Builds | 1.0 | Baselined | Platform Eng. | Head of Eng. | `04-verification/YQ-RB-001_Reproducible-Builds.md` | YQ-TSTP-001, YQ-ARCH-001 |
| `YQ-LEG-001` | Privacy and Compliance | 1.0 | Baselined | Platform Eng. | Head of Eng. | `05-compliance/YQ-LEG-001_Privacy-and-Compliance.md` | YQ-ARCH-001 |
| `YQ-UJ-001` | Admin Team Journey | 1.0 | Baselined | Platform Eng. | Head of Eng. | `06-user-journeys/YQ-UJ-001_Admin-Team-Journey.md` | YQ-SRS-001, YQ-UJ-002 |
| `YQ-UJ-002` | Requester User Journey | 1.0 | Baselined | Platform Eng. | Head of Eng. | `06-user-journeys/YQ-UJ-002_Requester-User-Journey.md` | YQ-SRS-001, YQ-UJ-001 |
| `YQ-PLAN-001` | Implementation Plan | 1.0 | Baselined | Platform Eng. | Head of Eng. | `07-planning/YQ-PLAN-001_Implementation-Plan.md` | YQ-REQ-002, YQ-SRS-001 |
| `YQ-PLAN-002` | App and Control Panel Plan | 1.0 | Draft | Platform Eng. | Head of Eng. | `08-product/YQ-PLAN-002_App-and-Control-Panel-Plan.md` | YQ-RFP-001, YQ-ARCH-001 |
| `YQ-RFP-000` | RFP Document Package Index | 1.0 | Draft | Platform Eng. | Head of Eng. | `08-rfp/README.md` | YQ-RFP-001..004 |
| `YQ-RFP-001` | RFP — Scope and Requirements | 1.0 | Draft | Platform Eng. | Head of Eng. | `08-rfp/YQ-RFP-001_Scope-and-Requirements.md` | YQ-PLAN-002 |
| `YQ-RFP-002` | RFP — Architecture and Stack | 1.0 | Draft | Platform Eng. | Head of Eng. | `08-rfp/YQ-RFP-002_Architecture-and-Stack.md` | YQ-ARCH-001 |
| `YQ-RFP-003` | RFP — Security, Compliance, ISO | 1.0 | Draft | Platform Eng. | Head of Eng. | `08-rfp/YQ-RFP-003_Security-Compliance-and-ISO.md` | YQ-LEG-001 |
| `YQ-RFP-004` | RFP — Delivery and Evaluation | 1.0 | Draft | Platform Eng. | Head of Eng. | `08-rfp/YQ-RFP-004_Delivery-Quality-and-Evaluation.md` | YQ-PLAN-001 |

## 3. Provenance

Version 1.0 of this register was established when the project documentation was consolidated
and reorganised from the agent spec folder `.kiro/specs/yachaq-platform/` (as of commit
`b78c1cd`) into the ISO-structured `docs/` tree above.

- Eleven substantive documents were migrated and assigned ISO identifiers.
- `docs/ARCHITECTURE.md` was migrated to `YQ-ARCH-001`.
- Two documents were **withdrawn and removed** as unusable, per engineering decision:
  - `VIOLATIONS.md` — empty file (0 bytes).
  - `TESTING_WORKBENCH_REQUIREMENTS.md` — truncated/corrupt (83 bytes). Superseded by
    `YQ-TSTP-001`.

The former `.kiro/specs/` folder is no longer part of the project and must not contain
project documentation.

## 4. Known Issues / Reconciliation Backlog

| Ref | Document | Issue | Action |
|-----|----------|-------|--------|
| ISS-01 | `YQ-ARCH-001` | Describes a module `yachaq-settlement` not declared in `yachaq-platform/pom.xml`; omits modules such as `yachaq-node` and `yachaq-gateway`. | Reconcile against the 18 declared Maven modules; re-baseline. |
| ISS-02 | `YQ-REQ-002`, `YQ-SRS-001`, `YQ-SDD-001` | Requirement/design numeric coverage and identifiers require verification against source. | Content audit and reconciliation pass. |
| ISS-03 | `YQ-PLAN-001` | Some completed tasks map to modules that are currently POM-only (no source). | Reconcile task status with module inventory. |
| ISS-04 | Repository | `README.md` links `CONTRIBUTING.md` and `LICENSE`, neither of which exists in the repository. | Add the files or correct the links. |

## 5. Revision History

| Version | Date | Status | Author | Change |
|---------|------|--------|--------|--------|
| 1.0 | 2026-10-14 | Baselined | Platform Eng. | Initial register; documentation migrated to ISO-structured `docs/` tree. |
| 1.1 | 2026-12-29 | Draft | Platform Eng. | Added YQ-PLAN-002 and YQ-RFP-000..004 for the app, control panel, and MCP RFP package. |
