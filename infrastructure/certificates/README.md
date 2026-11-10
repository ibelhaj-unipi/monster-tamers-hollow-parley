# Certificates

**Status: DESIGN ONLY.** Nothing here runs yet.

The design is in [ADR-0002 — Certificate and trust design](../../docs/architecture/adr-0002-certificate-and-trust.md). The `pki-init` image and script that generate the local CA and per-server certificates are added in DRAFT-48.

## Rules for this folder

- **Never commit private keys, keystores or generated certificates.** Every checkout generates its own CA and leaves at `docker compose up` time, into Docker volumes. `.gitignore` blocks `*.key`, `*.p12`, `*.pfx`, `*.jks` and `/.local-pki/` as a safety net.
- Only source belongs here: the `pki-init` Dockerfile, script and certificate profile/config files. None of them contain secrets.
- Tests that need certificates (valid, expired, wrong-SAN, untrusted CA) generate them during the test run. Test keys are not committed either.
- The certificate inventory (servers, SANs) and the hop list live in ADR-0002 §3. Change a Compose service name or add a TLS hop? Update the ADR in the same PR.
