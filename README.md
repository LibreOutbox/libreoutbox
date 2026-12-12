# LibreOutbox

[![CI](https://github.com/LibreOutbox/libreoutbox/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/LibreOutbox/libreoutbox/actions/workflows/ci.yml)
[![CodeQL](https://github.com/LibreOutbox/libreoutbox/actions/workflows/codeql.yml/badge.svg?branch=main)](https://github.com/LibreOutbox/libreoutbox/actions/workflows/codeql.yml)
[![OpenSSF Scorecard](https://api.scorecard.dev/projects/github.com/LibreOutbox/libreoutbox/badge)](https://scorecard.dev/viewer/?uri=github.com/LibreOutbox/libreoutbox)
[![Release](https://img.shields.io/github/v/release/LibreOutbox/libreoutbox?sort=semver)](https://github.com/LibreOutbox/libreoutbox/releases)
[![License: AGPL-3.0](https://img.shields.io/badge/license-AGPL--3.0-blue)](LICENSE)
[![Java 25](https://img.shields.io/badge/java-25-ED8B00?logo=openjdk&logoColor=white)](#prerequisites)
[![Conventional Commits](https://img.shields.io/badge/Conventional%20Commits-1.0.0-fe5196?logo=conventionalcommits&logoColor=white)](https://www.conventionalcommits.org)
[![Discord](https://img.shields.io/badge/chat-Discord-5865F2?logo=discord&logoColor=white)](https://discord.gg/GAKrpYvFgD)

LibreOutbox is provider-agnostic, open-source email infrastructure: one API for transactional email,
contacts, templates, sequences and campaigns that you host yourself, in front of whichever email
provider you choose (an SMTP relay or an email service such as Brevo). It runs on PostgreSQL, scales
out by running more nodes of the same application, and renders templates only through the separate,
sandboxed [renderer service](https://github.com/LibreOutbox/libreoutbox-renderer). The optional
[dashboard](https://github.com/LibreOutbox/libreoutbox-web) is a separate project too.

The product documentation (self-hosting, configuration, API, architecture) is at
<https://docs.libreoutbox.com>; its source is the
[libreoutbox-docs](https://github.com/LibreOutbox/libreoutbox-docs) repository.

## Try it

Docker is all you need: the root `compose.yaml` runs PostgreSQL, the renderer, the server, the
dashboard and Mailpit with demo-only settings.

```sh
docker compose up -d
```

Open the dashboard on <http://localhost:3000> and complete the first-run setup with the setup code
`trial-setup-code`. To send email, add an SMTP provider with host `mailpit`, port `1025` and no
transport security; every email lands in Mailpit on <http://localhost:8025>. The API listens on
<http://localhost:8080>. `docker compose down -v` removes the stack and its data. The trial's secrets
are published in the file: never use it in production (see `deploy/compose.yaml`).

## Prerequisites

- JDK 25 (Temurin recommended). Gradle can also download it through its toolchain support.
- The [libreoutbox-renderer](https://github.com/LibreOutbox/libreoutbox-renderer), to render
  templates: its published image (below), or a checkout with its Node.js version.
- Docker, for the integration tests (the renderer and PostgreSQL run in Testcontainers; see
  [CONTRIBUTING](CONTRIBUTING.md)).

## Run locally

The `local` profile uses an embedded H2 database stored in `./data/libreoutbox.mv.db` relative to the
server's working directory, a development-only encryption key and a console email provider that logs
instead of sending.

1. Start the renderer with `docker compose up -d renderer`, or from its checkout (`npm ci`, then
   `npm run dev`). It listens on <http://localhost:8090>, the server's default
   `libreoutbox.renderer.url`.
2. Start the server on <http://localhost:8080>:

   ```sh
   ./gradlew :libreoutbox-server:bootRun --args='--spring.profiles.active=local'
   ```

   In IntelliJ IDEA, set **Active profiles** to `local` in the `LibreOutboxApplication` run
   configuration. On the first start the server logs a one-time setup code for the first-run setup.
3. Optionally start the dashboard from its checkout with `LIBREOUTBOX_API_URL=http://localhost:8080`.
   It runs on <http://localhost:3000>, the origin the `local` profile allows.

The interactive API reference is served at <http://localhost:8080/internal/swagger-ui.html>.

## Test

```sh
./gradlew spotlessApply check
```

`check` runs formatting, Checkstyle, Error Prone, unit, integration (H2 and PostgreSQL) and
architecture tests and the coverage gate. `./gradlew test` runs only the fast unit tests.

## Contributing and community

- [Contributing guide](CONTRIBUTING.md) and the development rules in [AGENTS.md](AGENTS.md)
- [Code of Conduct](CODE_OF_CONDUCT.md), [Governance](GOVERNANCE.md), [Support](SUPPORT.md)
- [Security policy](SECURITY.md): report vulnerabilities privately
- [Trademark policy](TRADEMARKS.md) and the [Contributor License Agreement](legal/CLA.md)

## License

LibreOutbox is licensed under the [GNU Affero General Public License v3.0](LICENSE).
