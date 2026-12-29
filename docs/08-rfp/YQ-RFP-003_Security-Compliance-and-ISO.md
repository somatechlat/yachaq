> **Document Control** · ID `YQ-RFP-003` · Version `1.0` · Status `Draft` · Owner `Yachaq Platform Engineering` · Approver `Head of Engineering` · Date `2026-12-29` · Standard `ISO/IEC 27001` · Classification `Internal`

# YACHAQ RFP — Security, Compliance, and ISO Mapping

## 1. Security Requirements

| ID | Requirement |
|----|-------------|
| RFP-SEC-01 | The JWT subject is the only identity for Data Subject actions. Request body identity fields are ignored or rejected. |
| RFP-SEC-02 | Every resource read and write checks ownership. A second DS gets HTTP 403. |
| RFP-SEC-03 | Dispute escrow hold and resolve require ownership of the consent contract. |
| RFP-SEC-04 | MCP tools never write to the database directly. Tokens are passed per call and never logged. |
| RFP-SEC-05 | Mobile tokens live in OS secure storage. Desktop tokens live in the OS keychain. |
| RFP-SEC-06 | Attestation fails closed when Play Integrity or DeviceCheck is not configured. |
| RFP-SEC-07 | No secret key has a default value. Local compose uses clearly marked local-only values. |
| RFP-SEC-08 | Audit receipts remain append-only. Verification runs on real PostgreSQL data. |

## 2. Privacy Requirements

1. Raw data stays on user devices.
2. Consent scope, purpose, duration, retention, and delivery mode are shown before grant.
3. Export and deletion requests are recorded in the audit ledger.
4. Control panel operators see audit receipts and metadata, not raw user data.

## 3. ISO-Style Documentation Map

| Area | Standard | Document |
|------|----------|----------|
| Requirements | ISO/IEC/IEEE 29148 | `YQ-RFP-001`, `YQ-SRS-001`, `YQ-REQ-002` |
| Architecture | ISO/IEC/IEEE 42010 | `YQ-RFP-002`, `YQ-ARCH-001` |
| Lifecycle | ISO/IEC/IEEE 12207 | `YQ-PLAN-001`, `YQ-PLAN-002` |
| Test process | ISO/IEC/IEEE 29119 | `YQ-TSTP-001` |
| Security and privacy | ISO/IEC 27001 | `YQ-RFP-003`, `YQ-LEG-001` |
| Document control | ISO 9001 | `YQ-DOC-000` |

This mapping is ISO-style structure only. It is not an ISO certification claim.
