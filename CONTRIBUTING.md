# Contributing to LibreOutbox

Thanks for helping! LibreOutbox is an AGPL-3.0 project. This guide explains how to set up a development
environment, the conventions we follow and how pull requests are reviewed.

## Before you start

- For anything larger than a small fix, please open an issue or discussion first so we can agree on the
  approach.
- Security problems go to [SECURITY.md](SECURITY.md), never to public issues.
- Be kind: we follow the [Code of Conduct](CODE_OF_CONDUCT.md).

## Contributor License Agreement

Before we can merge your first pull request, you need to accept the
[Contributor License Agreement](legal/CLA.md) (companies: the [Corporate CLA](legal/CORPORATE-CLA.md)).
The [CLA Assistant](https://cla-assistant.io) bot comments on your first pull request; you sign by
clicking its link and signing in with GitHub. It is a one-time step. The CLA is a
licence grant (you keep your copyright) and includes a promise that every contribution stays available
under an open-source licence. It also allows us to fund development through the hosted edition and
commercial licences.

## Development setup

A local JDK 25 (Temurin recommended) is optional. Gradle selects JDK 25 through its toolchain support
and downloads it when no matching JDK is installed (foojay resolver), and the Gradle daemon JVM is pinned
in `gradle/gradle-daemon-jvm.properties`. IntelliJ IDEA picks both up when you open the project as a
Gradle project, so no manual SDK setup is needed.

```sh
# Run the full verification (formatting, static analysis, unit, integration and architecture tests, coverage)
./gradlew spotlessApply check
```

See the [README](README.md) for running the server, the renderer and the dashboard locally.

Integration tests run against H2 and against PostgreSQL, with the real template renderer and
PostgreSQL in Testcontainers, so Docker must be running. They use the renderer image
`libreoutbox-renderer:local`: tag the release pinned in `deploy/compose.yaml`, which CI tests against,
or build it from a renderer checkout to test renderer changes.

```sh
image="$(docker compose -f deploy/compose.yaml --env-file deploy/.env.example config --images renderer)"
docker pull "$image"
docker tag "$image" libreoutbox-renderer:local
```

## Conventions

The rules for humans and coding agents alike are in [AGENTS.md](AGENTS.md). In short:

- Feature-based packages (`com.libreoutbox.<feature>`) split by type (`api`, `service`, `repository`, …);
  shared code in `common`, extension points in `spi`.
- Every endpoint declares `@PreAuthorize` and OpenAPI documentation; every query is scoped to a
  workspace.
- Liquibase YAML migrations only, never edit a released change set.
- Tests for normal behaviour, validation, authorization and failure paths; the coverage gate is 80%
  lines / 70% branches.
- `./gradlew spotlessApply` formats the code (google-java-format, AOSP style).

## Commits and pull requests

- Use [Conventional Commits](https://www.conventionalcommits.org): `feat(contacts): add CSV import`,
  `fix(delivery): retry on 421 replies`, `docs: …`. Breaking changes use `feat!:` or a
  `BREAKING CHANGE:` footer. Pull request titles must follow the same format because we squash-merge.
  `feat`, `fix` and `build` (changes to what ships, such as runtime dependencies) lead to a release;
  `chore` is for tooling.
- Keep pull requests focused and include tests and OpenAPI documentation updates. Product documentation
  lives in the separate libreoutbox-docs repository.
- CI must be green: build and tests, CodeQL, dependency review, secret scanning, workflow linting and
  the CLA Assistant check.
- A maintainer reviews every change. Versions and the changelog are generated automatically from commit
  messages when a release is cut.
