> **Document Control** · ID `YQ-TSTP-001` · Version `1.0` · Status `Baselined` · Owner `Yachaq Platform Engineering` · Approver `Head of Engineering` · Date `2026-10-14` · Standard `ISO/IEC/IEEE 29119` · Classification `Internal`

# Yachaq Platform — Test Plan

> **Title:** Test Plan  
> **Related:** YQ-SRS-001, YQ-SDD-001, YQ-RB-001

## 1. Introduction

### 1.1 Purpose

This test plan defines how the Yachaq Platform is verified: the test levels, the tooling,
the environments, the entry/exit criteria, and the responsibilities. It documents the test
regime **as implemented in the source tree** and is traceable to the requirements
(`YQ-REQ-002`, `YQ-SRS-001`) and design (`YQ-SDD-001`).

### 1.2 Scope

In scope: the Java 21 modules under `yachaq-platform/` that contain executable tests —
`yachaq-core`, `yachaq-node`, `yachaq-api`, and `yachaq-blockchain`. Out of scope: modules
without test sources (`yachaq-consent`, `yachaq-audit`, `yachaq-financial`, `yachaq-query`,
`yachaq-screening`, `yachaq-privacy`, `yachaq-verification`, `yachaq-fraud`, `yachaq-graph`,
`yachaq-cleanroom`, `yachaq-market`, `yachaq-iot`, `yachaq-gateway`) and generated artifacts.

## 2. Test Items

| Module | Test classes (`*Test.java`) | Notes |
|--------|------------------------------|-------|
| `yachaq-api` | 47 | GraphQL/API surface, property + integration tests |
| `yachaq-node` | 34 | Node kernel, vault, keys, extractor, labeler |
| `yachaq-core` | 1 | Domain journals |
| `yachaq-blockchain` | 1 | Contract service |
| **Total** | **81** | |

## 3. Test Approach

Testing is layered:

1. **Property-based testing (primary).** Business invariants are expressed as generative
   properties using **jqwik** (`net.jqwik` 1.8.2 with `jqwik-spring` 0.12.0). 73 classes
   (`*PropertyTest`) carry 65 `@Property`-annotated test classes. This is the dominant level
   and is used to assert invariants across wide input spaces (consent, privacy budget,
   cryptography, token, screening, escrow, reputation, etc.).
2. **Integration testing.** Component interaction is verified with Spring Boot
   (`@SpringBootTest` in 19 classes) and **Testcontainers** 1.19.3 for a real PostgreSQL
   instance (`TestcontainersConfiguration`). Dedicated integration suites:
   `ApiIntegrationTest`, `RateLimitIntegrationTest`, `RequesterSDKIntegrationTest`.
3. **Acceptance / security gates.** `AcceptanceSecurityGatesTest` encodes release gates.

**Fidelity policy.** Tests exercise real infrastructure (PostgreSQL via Testcontainers) and
avoid mocks. `spring-boot-starter-test` (JUnit 5 + AssertJ) is the base; `mockito-core` is
declared only in the `yachaq-sdk` module and is not currently used by any test.

## 4. Test Environment

- **JDK:** 21 (Maven compiler `source`/`target` = 21).
- **Build:** Maven, `maven-surefire-plugin` 3.2.3 (no test includes/excludes customisation).
- **Database:** PostgreSQL, provided at test time by Testcontainers (no external service
  required).
- **Repositories:** Hyperledger Besu and Consensys Maven repositories are configured for
  blockchain/Web3J dependencies.

## 5. Entry and Exit Criteria

- **Entry:** the project compiles with JDK 21 (`mvn -q -DskipTests compile`) and the
  Testcontainers runtime (Docker) is available.
- **Exit:** all tests pass via `mvn test` with no failures and no errors; no test is
  disabled/skipped without a recorded rationale.

## 6. Execution

```bash
# All tests
mvn test

# A single module
mvn -pl yachaq-api test

# A single test class
mvn test -Dtest="ConsentServicePropertyTest"
```

## 7. Roles and Responsibilities

| Role | Responsibility |
|------|----------------|
| Platform Engineer | Authors and maintains tests; keeps them green. |
| Head of Engineering | Approves this plan and accepts release evidence. |

## 8. Risks and Constraints

- **JDK/Docker dependency.** The suite requires JDK 21 and a working container runtime; it
  cannot run in an environment without them.
- **Declared-but-unused tooling.** `archunit` (1.2.1) is declared as a version property but
  no architecture rules are wired; `mockito-core` is declared in `yachaq-sdk` but unused.
- **Coverage gaps.** Modules listed in §1.2 have no test sources and are not covered by the
  current suite.

## 9. Revision History

| Version | Date | Status | Author | Change |
|---------|------|--------|--------|--------|
| 1.0 | 2026-10-14 | Baselined | Platform Eng. | Initial test plan authored from the implemented test suite. Supersedes the withdrawn `TESTING_WORKBENCH_REQUIREMENTS.md`. |
