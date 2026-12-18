# 14 — Spring Cloud Contract on the supplier call — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The supplier's `POST /lieferant/bestellung` is a Spring Cloud Contract: tests for the provider
(`supplier-stub`), stubs for the consumer (`forge-service`'s `HttpSupplier`), and readable documentation.

**Architecture:** Four YAML contracts in `supplier-stub`; the SCC Maven plugin generates MockMvc tests against
`LieferantController` and attaches a `stubs` jar. `forge-service` takes that jar from the same reactor as a test
dependency and runs `HttpSupplier` against Stub Runner (CLASSPATH mode).

**Tech Stack:** Spring Cloud 2025.1.4 (Spring Cloud Contract 5.x), Spring Boot 4.1.2, JUnit 5, Maven reactor of 14.

**Spec:** `14-contracts-grpc/docs/superpowers/specs/2026-12-18-14-spring-cloud-contract-design.md`

## Global Constraints

- Spring Cloud BOM `2025.1.4`, imported only in `14-contracts-grpc/pom.xml` `dependencyManagement`.
- Status codes and quantities in contracts are exact values, never matched by type.
- Code, POM, YAML comments in English; docs in Russian; every commit has an impact file (RU+EN).
- Enforcer `DependencyConvergence` must stay green (lesson from 28: a new library can bring a second major of a
  transitive dependency).
- Build: `./mvnw -f 14-contracts-grpc/pom.xml verify` (Dmitry or CI).

## Review Focus

1. A contract whose request matcher is too loose: a request with another `ArtNr` hits the `geliefert` stub —
   the consumer test for FOO must get 17, not 0 (Task 2 `unknownArticleIs17`).
2. Stub Runner finds no stubs (wrong ids/classifier) and the test passes vacuously — the consumer test must fail
   when the stub port is unreachable (Task 2 asserts a concrete result per case, never only "no exception").
3. Content type: `HttpSupplier` sends `application/xml` with or without charset; the contract must match what it
   really sends (Task 2 runs the real `HttpSupplier`).
4. Dependency convergence after adding SCC (Task 1 `verify` with the enforcer).
5. The generated provider test for `unlesbar` must assert 400, not just "an answer" (Task 1 contract).

---

### Task 1: Provider contracts in supplier-stub

**Files:**
- Modify: `14-contracts-grpc/pom.xml` (import `spring-cloud-dependencies` 2025.1.4; manage the
  `spring-cloud-contract-maven-plugin` version via `${spring-cloud-contract.version}` or the BOM)
- Modify: `14-contracts-grpc/supplier-stub/pom.xml` (test dep `spring-cloud-starter-contract-verifier`; plugin
  `spring-cloud-contract-maven-plugin` with `<extensions>true</extensions>`, `testFramework` JUNIT5,
  `baseClassForTests` = `de.ibikus.appa.hephaestus.contracts.supplier.SupplierContractBase`)
- Create: `14-contracts-grpc/supplier-stub/src/test/java/de/ibikus/appa/hephaestus/contracts/supplier/SupplierContractBase.java`
- Create: `14-contracts-grpc/supplier-stub/src/test/resources/contracts/lieferant/{geliefert,unbekannt,nicht-lieferbar,unlesbar}.yml`

**Interfaces:**
- Produces: artifact `de.ibikus.appa.hephaestus:contracts-grpc-supplier-stub:0.1.0-SNAPSHOT:stubs` (jar) with the
  WireMock mappings of the four contracts.

- [ ] **Step 1: Write the contracts** (they are the tests):

| file | request body | response |
|---|---|---|
| `geliefert.yml` | `<Bestellung><ArtNr>IRON-01</ArtNr><Menge>5</Menge></Bestellung>` | 200, `<Antwort><Status>0</Status><Liefermenge>5</Liefermenge></Antwort>` |
| `unbekannt.yml` | ArtNr `FOO`, Menge `1` | 200, Status 17, Liefermenge 0 |
| `nicht-lieferbar.yml` | ArtNr `MITHRIL-01`, Menge `1` | 200, Status 42, Liefermenge 0 |
| `unlesbar.yml` | `kein xml` | 400, `<Fehler>Bestellung unlesbar</Fehler>` |

  Request: `POST /lieferant/bestellung`, `Content-Type: application/xml`; for the three XML cases a
  `matchers.body` entry by XPath on `/Bestellung/ArtNr` (and `Menge`) so the stub matches regardless of whitespace.
  Each file starts with a `description` written for a reader (it is the documentation).

- [ ] **Step 2: Run to verify the generated tests fail without the base class**
  Run: `./mvnw -f 14-contracts-grpc/pom.xml -pl supplier-stub verify`
  Expected: FAIL — `SupplierContractBase` not found (compile error in generated tests).

- [ ] **Step 3: Implement `SupplierContractBase`** — `@BeforeEach void setUp()` calls
  `RestAssuredMockMvc.standaloneSetup(new LieferantController())`. No Spring context, no server.

- [ ] **Step 4: Verify**
  Run: `./mvnw -f 14-contracts-grpc/pom.xml -pl supplier-stub verify`
  Expected: BUILD SUCCESS, 4 generated tests passed, `target/*-stubs.jar` present, enforcer green.
  Then break it on purpose (change `NICHT_LIEFERBAR` to 43 locally): the generated test for `nicht-lieferbar`
  fails; revert.

- [ ] **Step 5: Commit** with impact file.

### Task 2: Consumer contract test in forge-service

**Files:**
- Modify: `14-contracts-grpc/forge-service/pom.xml` (test deps `spring-cloud-starter-contract-stub-runner` and
  `contracts-grpc-supplier-stub` with `<classifier>stubs</classifier>`, `<version>${project.version}</version>`,
  test scope; exclude transitive deps of the stubs artifact)
- Create: `14-contracts-grpc/forge-service/src/test/java/de/ibikus/appa/hephaestus/contracts/forge/adapter/out/supplier/SupplierContractTest.java`
- Modify: `.../adapter/out/supplier/SupplierAclTest.java` (remove `status0IsDelivered`, `status42…`, `status17…`)

**Interfaces:**
- Consumes: the `stubs` artifact of Task 1; `new HttpSupplier(String baseUrl, Duration timeout)`,
  `order(String material, int quantity) -> SupplyResult`.

- [ ] **Step 1: Write the failing test** — JUnit 5 with `@AutoConfigureStubRunner` needs a Spring test context;
  use the extension form instead: `@RegisterExtension static StubRunnerExtension supplier = new StubRunnerExtension()
  .downloadStub("de.ibikus.appa.hephaestus", "contracts-grpc-supplier-stub", "+", "stubs")
  .stubsMode(StubRunnerProperties.StubsMode.CLASSPATH)`; `HttpSupplier` at
  `supplier.findStubUrl("contracts-grpc-supplier-stub")`, timeout 2 s.

```java
@Test void deliveredIs0()        { assertThat(supplier().order("IRON-01", 5)).isEqualTo(new Delivered(5)); }
@Test void unknownArticleIs17()  { assertThat(supplier().order("FOO", 1)).isEqualTo(new PermanentFailure(PermanentFailure.UNKNOWN_ARTICLE)); }
@Test void notDeliverableIs42()  { assertThat(supplier().order("MITHRIL-01", 1)).isEqualTo(new PermanentFailure(PermanentFailure.NOT_DELIVERABLE)); }
```

- [ ] **Step 2: Run to verify it fails** before the pom change
  Run: `./mvnw -f 14-contracts-grpc/pom.xml -pl supplier-stub,forge-service verify -Dtest=SupplierContractTest -Dsurefire.failIfNoSpecifiedTests=false`
  Expected: FAIL (compile error: StubRunnerExtension unknown).

- [ ] **Step 3: Add the test dependencies; remove the three cases from `SupplierAclTest`.**

- [ ] **Step 4: Verify the whole subproject**
  Run: `./mvnw -f 14-contracts-grpc/pom.xml verify`
  Expected: BUILD SUCCESS; `SupplierContractTest` 3/3; `SupplierAclTest` 3/3 (slow, nonsense, unreachable).

- [ ] **Step 5: Commit** with impact file.

### Task 3: Documentation

**Files:**
- Modify: `14-contracts-grpc/docs/learning-notes.md` — new section «Spring Cloud Contract: поставщик» (producer-driven;
  contract → generated provider test + stubs-jar → consumer test; the YAML files as API description by example,
  linked, not copied; why the gRPC quote stays on Pact: SCC 5 has only experimental gRPC with binary bodies and no
  `grpc-status` check); fix the «gRPC» row of the Pact/SCC table.
- Modify: `14-contracts-grpc/docs/architecture.md` — table «Где живут контракты»: row for `supplier-stub/src/test/resources/contracts/lieferant/`.
- Modify: `docs/follow-ups.md` (remove the SCC line), `docs/textbook/questions.md` (questions of this branch).

- [ ] **Step 1: Write the docs.** - [ ] **Step 2: Commit** with impact file.
