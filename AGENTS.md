# Repository development rules

LibreOutbox is an AGPL-3.0 open-source project. Code, examples, dependencies and documentation must stay
independent of any private or consuming application. Security is the first priority, followed by
performance, correctness, maintainability and test quality.

## Project layout

- Java 25 (LTS), Gradle Wrapper with the **Groovy** DSL, Spring Boot 4. Shared build logic lives in the
  `build-logic` convention plugins; dependency versions live in `gradle/libs.versions.toml`.
- `libreoutbox-core` is a library containing every feature, the extension SPIs (`com.libreoutbox.spi`)
  and the Spring Boot auto-configuration. `libreoutbox-server` is the thin runnable application; keep
  behaviour out of it.
- Packages are feature-based (`com.libreoutbox.<feature>`), and each feature is split by type into
  `api`, `api.dto`, `entity`, `repository`, `service`, `validation`, `policy`, `mapper`, `model`,
  `engine` and `provider` sub-packages as needed. Code shared by several features lives in
  `com.libreoutbox.common`; `common` must never depend on a feature. Features talk to each other through
  services, never through another feature's repositories. ArchUnit tests enforce these rules.
- Extension points for private editions are interfaces in `com.libreoutbox.spi`. Core registers a
  default implementation with `@ConditionalOnMissingBean`; never reference a concrete edition from core.

## Security

- Declare an explicit `@PreAuthorize` on every API operation, even when the class has one, using the
  permission catalog (`@PreAuthorize("@authz.can('contacts:write')")`). Public endpoints are listed in the
  security configuration and annotated `@PreAuthorize("permitAll()")`.
- Enforce workspace (tenant) scope in services, repositories, background jobs, caches and event
  correlation: every repository method for workspace data takes the workspace id. Never trust a
  workspace id or resource id from a request without checking membership and ownership.
- Never log or return secrets, credentials, API keys, session tokens, password hashes or email content.
  Return write-only secrets as "configured" flags. Console delivery exists only for local development.
- Store secrets encrypted with the envelope encryption service; store tokens and API keys only as hashes.
  Compare secrets in constant time.
- Treat templates, predicates, webhook URLs, SMTP hosts and imported data as untrusted input: validate
  sizes and shapes, render templates only through the sandboxed engine, and route outbound connections
  through the network destination policy (SSRF protection).
- Component versions leave the server only through `GET /api/v1/system/versions` (`system:read`), which
  `libreoutbox.versions.enabled=false` empties. Never add a version to public endpoints, headers,
  emails or error responses. The update check sends no installation data.
- Prefer secure defaults: deny by default, short-lived tokens, no self sign-up unless enabled, no
  verbose error details in responses.
- Build every link LibreOutbox puts into emails or shows for provider set-up (body and
  `List-Unsubscribe` unsubscribe links, open pixel, click redirect, provider feedback webhook) through
  `EmailLinks` (`com.libreoutbox.common.links`), which applies the workspace's link templates; never
  from `libreoutbox.public-url` directly. The public URL itself is for instance-level URLs (MCP
  resource, OAuth issuer).

## Cryptography

LibreOutbox is designed to stay secure against cryptographically relevant quantum computers (NSA CNSA
2.0, NIST IR 8547: RSA and elliptic curves are deprecated from 2030 and disallowed from 2035).

- Data at rest uses symmetric primitives only: envelope encryption with AES-256-GCM (`SecretEncryptor`),
  256-bit keys (KEKs in `LIBREOUTBOX_ENCRYPTION_KEYS` must be exactly 32 bytes, checked at start-up) and
  96-bit random nonces. Never add AES-128, CBC/ECB, unauthenticated modes or home-made constructions.
- Every stored ciphertext carries its algorithm identifier (`A256GCM:` prefix) and its KEK id, so a new
  algorithm can be added next to the current one and secrets re-encrypted gradually. Reading must keep
  accepting every identifier still present in a database; unknown identifiers fail closed.
- Hashes and MACs are SHA-256 or stronger (HMAC-SHA256 for webhook signatures, SHA-256 for token
  hashes and PKCE). Never SHA-1 or MD5, not even for non-security identifiers. Passwords use Argon2id.
- Tokens, codes and API keys are 256-bit `SecureRandom` values (`SecureTokens`), stored only as SHA-256
  hashes and looked up by hash. Prefer opaque tokens over signed ones when only LibreOutbox verifies
  them (OAuth access tokens are opaque for that reason; there is no JWKS).
- No new RSA, ECDSA, EdDSA or (EC)DH use without a written post-quantum plan in the pull request:
  prefer symmetric designs; where third parties must verify signatures, plan ML-DSA (FIPS 204) once
  the JOSE/COSE identifiers are standardised. Key exchange in transit is TLS: keep TLS on standard
  JDK/OpenSSL stacks so hybrid ML-KEM key exchange (X25519MLKEM768) arrives with platform upgrades.
- Shared secrets supplied by users (webhook signing secrets) need at least 32 characters.

## Performance and scalability

LibreOutbox must stay fast with many tenants sending thousands of emails per second. Every design
decision considers performance and scale, and documents the expected load when it is not obvious.

- Design for horizontal scaling: application nodes and supporting services are stateless and can run as
  several replicas. Shared state lives in the database; background work is claimed safely across nodes
  (clustered Quartz, row locks with `SKIP LOCKED`), and nothing assumes a single instance.
- No single point of failure on the delivery path. Calls to other services and providers use timeouts,
  bounded retries with backoff and backpressure; work is durable, so an outage delays email instead of
  losing it.
- Process work in batches: claim, render, send and persist in bounded batches instead of one round trip
  per recipient. Use batch inserts and updates, avoid N+1 queries, and keep transactions short (never
  hold one open across network calls).
- Every query that grows with data uses an index and a bounded page or keyset pagination; no unbounded
  lists, loops or in-memory collections over tenant data. Check new queries against the expected volume.
- Keep the hot path lean: no per-message reflection, template recompilation or repeated lookups that can
  be cached safely (caches stay workspace-scoped and bounded).
- Isolate tenants for fairness as well as security: one workspace's large campaign must not starve
  others (per-workspace limits, fair claiming, provider rate limits).
- Measure instead of guessing: add load or benchmark tests for throughput-critical paths and record the
  results and assumptions in the pull request or in a code comment next to the benchmark.

## Persistence

- Model application persistence with JPA entities and Spring Data repositories. Prefer derived queries,
  JPQL, Specifications and repository locks over native queries; no raw JDBC for feature persistence.
- Application tables live in the `libreoutbox` schema (no table prefix); Flowable owns the `flowable`
  schema and Quartz the `quartz` schema (`DatabaseSchemas`). Schemas are created at start-up by
  `DatabaseSchemaInitializer`, never by change sets. Use native Liquibase YAML change types only (no raw
  SQL, `sql` or `sqlFile` changes); one changelog file per change set group under
  `libreoutbox-core/src/main/resources/db/libreoutbox/changes`, never edit a released change set. Change
  sets for another schema set `schemaName` explicitly. Migrations must work on both H2 and PostgreSQL,
  and integration tests run against both.

## API

- Keep API DTOs separate from entities and in separate files; prefer records for immutable DTOs. Use
  Lombok selectively; avoid entity `@Data` and generated relationship-based equality.
- Controllers map `/v1/...`; `WebConfiguration` serves them under `/api`. Operational endpoints live
  under `/internal` and are never exposed publicly. Every `@RestController` carries
  `@ConditionalOnNodeRole(NodeRole.API)`.
- Validate request boundaries with Bean Validation and `@Valid`. Return the shared error shape
  (`ErrorResponses`: `error.code`, `error.message`, `error.details`, `error.fields`, `timestamp`, `path`,
  `traceId`) with stable public error codes (`ErrorCode`) and field-level errors.
- Document every operation, parameter, request and response model and every applicable error response
  with OpenAPI annotations, and keep the annotations and the generated OpenAPI spec
  (`/internal/openapi`) complete and in sync with behaviour changes. Product documentation (guides,
  configuration reference, API contract) lives in the separate libreoutbox-docs repository, not here.

## Sequence engine (Flowable)

- Sequences run on Flowable (process engine only). The compiler writes every BPMN expression itself;
  never pass user input (predicates, durations, keys, reasons) to the engine's expression language.
  Decisions such as conditions are computed by LibreOutbox code in a delegate and stored as variables.
- Every Flowable query or deployment carries the workspace id as tenant id (`SequenceEngine`); never
  query the engine per incoming event (use LibreOutbox's indexed tables such as `sequence_run_waits`).
- Keep process variables small (ids, an outcome, dates); data lives in LibreOutbox's tables, which stay
  the read model for the API. Network calls never run inside an engine transaction: use an external
  worker task (as `WEBHOOK` does).

## MCP server

- The MCP server lives at `/mcp` (stateless streamable HTTP, `api` nodes), outside `/api`. Tools are
  thin `@McpTool` methods on `McpToolSet` beans in `com.libreoutbox.mcp.api` that call the same
  services as the REST API, with the same explicit `@PreAuthorize` permission.
- One connection (an OAuth grant of one user and one client) may use several workspaces. `workspaceId`
  is a required argument of every workspace-scoped tool, validated on every call against the
  connection's granted workspaces (read from the database, so removing one takes effect at once) and
  the user's current membership; the call then holds the user's current role's permissions limited to
  the granted scopes. A workspace that is not allowed yields `WORKSPACE_NOT_ALLOWED`, the same whether
  it exists or not. `list_workspaces` is the only tool without a workspace. Access tokens name no
  workspace.
- Only OAuth access tokens issued by the authorization server for the MCP resource are accepted
  (audience-bound, RFC 8707). API keys, sessions and external identities never authenticate on `/mcp`.
  OAuth clients are identified only by client ID metadata documents (CIMD); there is no dynamic client
  registration. Document fetches go through the SSRF-hardened fetcher with size, time and rate limits.
- Parity: whatever a user can do in the dashboard or the REST API is possible through MCP within the
  same permissions, so every new user-facing feature ships with its MCP tools. Only these stay
  human-only: creating or revealing API keys, managing OAuth connections, members, invitations and
  roles, workspace settings and deletion, component versions, and anything that returns a secret
  (provider and webhook secrets may be set, never read).
- Every tool is publishable in the Claude and ChatGPT directories (`McpToolComplianceTest` enforces
  it): a unique snake_case name of at most 64 characters, a human-readable `title`, a description of
  what it does and when to use it, and all four annotations stated explicitly. Reads (`list_`, `get_`,
  `find_`, `search_`, `estimate_`, `preview_`, `validate_`) are `readOnlyHint = true`; deletes,
  removals, cancellations, publications and irreversible sends are `destructiveHint = true`; anything
  that emails real recipients or triggers sequences is `openWorldHint = true`.
- Input schemas are tight: every parameter has a description, and Bean Validation bounds (`@Min`,
  `@Max`, `@Size`, `@Pattern`, enums) are part of the schema. Every tool has an output schema; results
  are small structured JSON objects, list tools are paginated (`page` and `size`, or `cursor` and
  `size` where the REST list is cursor-based; `size` at most 100) and never return secrets or
  credentials. Email content is returned only where the user asked for it (template previews and
  revisions, the sent-email preview, with possibly one-time links removed).
- Tool failures are `isError` results with stable error codes, never protocol errors. High-impact
  actions use a confirmation flow: a prepare tool returns a summary and a one-time token, and the
  confirm tool runs only after the user's explicit approval (as for campaign launches). Descriptions
  ask the assistant to confirm deletes, cancellations, publications and resumes with the user.
- Server instructions (`spring.ai.mcp.server.instructions`) and the `McpGuides` resources explain the
  workflow (list_workspaces first; templates with layouts and partials; sequences); keep them in sync
  with the tools.

## Background work and observability

- Periodic work is a `PeriodicJob` bean (clustered Quartz, runs on `scheduler` nodes, one execution at
  a time across the cluster); never `@Scheduled` for periodic jobs. Background consumers run only on
  `worker` nodes (`@ConditionalOnNodeRole(NodeRole.WORKER)`).
- Log with SLF4J; never log request bodies, secrets, tokens or email content (HTTP logging is Logbook
  without bodies). Log exception types rather than messages when a message may contain data. The
  first-run setup code banner is the only documented exception.

## Implementation conventions

- Prefer SOLID, DRY and KISS. Small methods with one responsibility and meaningful names. Keep
  orchestration methods small and composable; extract validation, policy, persistence, mapping and
  provider calls into named collaborators.
- Use declarative HTTP interfaces for fixed integrations. User-configured webhooks use the controlled
  HTTP executor.
- Use typed, validated `@ConfigurationProperties` for operational settings (timeouts, schedules,
  limits, retention). Keep protocol constants fixed and explain non-obvious choices in comments.
- Use explicit braces with bodies on separate lines, imports rather than inline fully qualified names,
  and blank lines between logical steps.
- Avoid speculative abstraction and speculative restrictions; reuse shared validators.

## Testing

- `test` runs fast unit tests in `src/test/java`; `integrationTest` runs the feature scenarios in
  `src/integrationTest/java` against H2 and `integrationTestPostgres` against PostgreSQL (Testcontainers);
  `architectureTest` runs ArchUnit rules in `src/architectureTest/java`. `check` runs them all; CI runs
  the PostgreSQL run as a parallel job.
- Cover normal behaviour, validation failures, boundaries, authorization (wrong role, wrong workspace,
  missing credentials) and failure paths. Don't add tests that only mirror boilerplate.
- Name tests `given_someStateOrBehaviour_when_methodName_then_expectedOutcome`. Use exact `// GIVEN`,
  `// WHEN` and `// THEN` stage comments without trailing prose, with a blank line before each stage that
  follows code. Prefer parameterized tests for multiple inputs. Use Mockito to isolate units.
- The coverage gate (80% lines, 70% branches, excluding DTOs, entities, models and configuration
  properties) must pass.

## Commands

All tooling runs through the Gradle Wrapper. Without a local JDK 25, run it in Docker:

```sh
docker run --rm --memory=4g -v "$PWD":/workspace -w /workspace -v libreoutbox-gradle:/root/.gradle \
  -v /var/run/docker.sock:/var/run/docker.sock -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal \
  eclipse-temurin:25-jdk ./gradlew spotlessApply check
```

The root `compose.yaml` is the one-command local trial (`docker compose up -d`: PostgreSQL, renderer,
Mailpit, server and dashboard on http://localhost:3000, with published demo-only secrets). For local
development without host tooling, start only the template renderer (and optionally PostgreSQL and
Mailpit) from it, then run the server with the `local` profile:

```sh
docker compose up -d renderer             # template renderer on http://localhost:8090
./gradlew :libreoutbox-server:bootRun --args='--spring.profiles.active=local'
```

A renderer built from a checkout replaces the published image with
`docker build -t libreoutbox-renderer:local ../libreoutbox-renderer` and
`LIBREOUTBOX_RENDERER_IMAGE=libreoutbox-renderer:local docker compose up -d renderer`. Keep the trial
file self-contained (no `.env`, build contexts or mounted files) and its secrets labelled demo-only;
`deploy/compose.yaml` is the production example.

- Format before verifying: `./gradlew spotlessApply`, then `./gradlew check` (formatting, Checkstyle,
  Error Prone, unit, integration and architecture tests, coverage gate).
- Build the container image: `./gradlew :libreoutbox-server:bootBuildImage`.

## Git

- Conventional Commits (`feat:`, `fix:`, `docs:`, `test:`, `refactor:`, `build:`, `ci:`, `chore:`), one
  logical change per commit; breaking changes use `!` or a `BREAKING CHANGE:` footer. release-please
  derives versions (SemVer) and the changelog from them. `feat`, `fix` and `build` commits open a
  release pull request, so use `build` only for changes to what ships (runtime dependencies, the image,
  the deployment example) and `chore` for tooling.
- Do not add `Co-Authored-By` (or any other co-author or AI attribution) trailers to commit messages.
- Commit messages, pull request descriptions and code comments are public. Describe what a change
  does and the rule it follows, not how the code could be attacked: do not explain potential attack
  vectors, exploit paths or weaknesses unless a maintainer explicitly asks for it. Naming a published
  advisory (a CVE or GHSA ID) is fine. Report suspected vulnerabilities privately, as the security
  policy describes.
