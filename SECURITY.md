# Security

## Reporting a vulnerability

Please do **not** open a public issue for security problems. Use GitHub's
[private vulnerability reporting](https://github.com/mtanalyze/mtanalyze/security/advisories/new)
for this repository.

## Data handling (what the application does and does not do)

MT Analyze is a local desktop application. SWIFT messages you open are processed in memory on your machine.

- **No network code.** The build fails if the project's own classes call sockets, `URLConnection`/`HttpURLConnection`/`HttpsURLConnection`,
  `HttpClient`, NIO socket/datagram channels, DNS lookups or start external processes (`forbiddenapis` check, see `pom.xml`).
  This is a static check of the project's own code. It does not cover dependencies at runtime.
- **One deliberate exception:** the context-menu entry "ISO 20022 documentation" and the links in the About dialog call
  `Desktop.browse(...)`. This only happens on a user click and hands a URL to the system browser. No message content is part of the URL.
- **Files written:** user settings via `java.util.prefs.Preferences` (registry on Windows) and, optionally, user-supplied
  dictionary files read from `~/.mtanalyze/`. Opened messages are read, never modified.
- **No telemetry, no update check.**

## Verifying a release

Each GitHub release carries the jar plus `.sha256`, `.sbom.json` (CycloneDX) and, when the scan ran, `.owasp.html`
(OWASP Dependency-Check report). The jar also has a build provenance attestation from the release workflow.

1. **Checksum.** Compute it and compare it with the `.sha256` file of the release, or with the artifact from Maven Central/your Nexus:

   ```text
   certutil -hashfile MT-Analyze-<version>.jar SHA256
   ```

   Provenance (GitHub CLI): `gh attestation verify MT-Analyze-<version>.jar --repo mtanalyze/mtanalyze`

2. **Signature (Maven Central).** Artifacts published to Central are GPG-signed (`.asc` next to each file).
   Verify with `gpg --verify <file>.asc <file>`.
3. **Source and build.** Check out the release tag and build it. Use `verify`, because the API check runs in that phase:

   ```text
   mvnw.cmd clean verify
   ```

4. **SBOM:** `mvnw.cmd -P sbom package` writes `target/bom.json` (CycloneDX).
5. **Vulnerability scan:** `mvnw.cmd -P owasp verify -Dnvd.api.key=<key>` (JDK 11+) writes `target/dependency-check-report.html`.
   The scan uses the NVD; the Sonatype OSS Index analyzer is switched off (`ossIndexAnalyzerEnabled=false`).
6. **Runtime check (recommended for banks).** Start the jar with outbound traffic blocked (firewall rule or no network) and
   observe it with Process Monitor/Wireshark while opening a few files. Our build check does not replace this.

## Supported versions

Only the latest release receives fixes.
