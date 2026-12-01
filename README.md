# LibreOutbox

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
- A checkout of [libreoutbox-renderer](https://github.com/LibreOutbox/libreoutbox-renderer) and its
  Node.js version, to render templates.
- Docker, only for the PostgreSQL integration tests (Testcontainers).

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
