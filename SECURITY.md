# Security policy

LibreOutbox handles email addresses, message content and provider credentials, so we treat security
reports as our highest priority.

## Reporting a vulnerability

**Please do not open public issues for security problems.**

- Preferred: use GitHub's private vulnerability reporting ("Report a vulnerability" on the
  [Security tab](https://github.com/LibreOutbox/libreoutbox/security/advisories/new)).
- Alternatively email **security@libreoutbox.com**.

Please include the affected version or commit, a description of the issue and its impact, and steps to
reproduce. We will:

1. acknowledge your report within **3 business days**,
2. confirm the issue and agree on a fix timeline within **10 business days**,
3. release a fix and publish a GitHub Security Advisory (with a CVE when appropriate), crediting you
   unless you prefer to stay anonymous.

We ask you to give us up to **90 days** to release a fix before disclosing publicly, and to avoid
accessing data that is not yours, degrading service for others or social engineering.

## Supported versions

| Version | Supported |
| --- | --- |
| latest `1.x` release | ✅ |

## Hardening guidance for operators

- Always set `LIBREOUTBOX_ENCRYPTION_KEYS` from a secret store and back it up; losing it makes stored
  provider credentials unrecoverable.
- Complete first-run setup (it needs the one-time setup code from the server log) before exposing a
  fresh installation to the internet, and expose only `/api/*`, `/.well-known/*` and `/mcp`.
- Run behind HTTPS and keep `libreoutbox.identity.secure-cookies=true`.
- Keep `libreoutbox.network.allow-private-networks` at its default, `false`, so user-configured SMTP
  servers and webhooks cannot reach internal networks. Enable it only when everyone who configures
  providers and webhooks is trusted, for example to use an SMTP relay on your own network.
- Images are signed with Sigstore cosign and ship SLSA build provenance; verify them before deploying
  ([Verify release images](https://docs.libreoutbox.com/self-hosting/security/#verify-release-images)).
