# MT Analyze

**English** | [Deutsch](README.de.md)

[![Release Build](https://github.com/mtanalyze/mtanalyze/actions/workflows/release.yml/badge.svg)](https://github.com/mtanalyze/mtanalyze/actions/workflows/release.yml)
[![Maven Central](https://img.shields.io/maven-central/v/com.mtanalyze/mtanalyze)](https://central.sonatype.com/artifact/com.mtanalyze/mtanalyze)
[![Quality gate status](https://sonarcloud.io/api/project_badges/measure?project=mtanalyze_mtanalyze2&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=mtanalyze_mtanalyze2)

An open-source desktop tool for viewing SWIFT MT files.

![MT Analyze screenshot](doc/images/gui.gif)

## Features

- **One table for all line items** — open several files in tabs, each with its own filters, column layout and detail panel. A tab is named after its file, also after dropping a file onto it.
- **Sequence designators from the SWIFT specification** — columns and detail rows use the sequence names of the message type (`A`, `A1`, `B1a`, `E1` ...), taken from the Prowide message classes.
- **Field meaning at a glance** — tooltips explain tags, qualifiers, components and qualifier values with the ISO 15022 description.
- **Filters** — dropdown value lists per column.
- **Detail panel** — Tags and Components of the selected line item, Source text, and a Notifications log.
- **SWIFT files with or without header** — open or drop SWIFT files with header, or paste a SWIFT file without header: its header is created from the message type, the direction (input or output) and the sender and receiver BICs, picked from a BIC list kept in Settings.
- **Copy to Excel** — copy the visible table tab-separated, with numbers in the decimal separator of your Excel.
- **Mask amounts and quantities** — replace every digit in the fields 19x and 36x of all messages in a tab with 9, for example to share test data.
- **English and German** — choose the language of the user interface in Settings.

---

## Getting Started

MT Analyze is a single self-contained JAR — no installation, no admin rights.

1. Download the latest `MT-Analyze-v<version>.jar` from [Releases](https://github.com/mtanalyze/mtanalyze/releases).
2. Double-click it, or run:

```bash
java -jar MT-Analyze-v<version>.jar
```

## Supported MT Types

| Group                              | MT Types                   |
|------------------------------------|----------------------------|
| Orders to Buy or Sell              | MT 502                     |
| Trade Confirmation and Allegement  | MT 509, 514, 515, 517, 518 |
| Transaction Processing             | MT 530                     |
| Securities Statements              | MT 535, 536, 537           |
| Settlement Instructions            | MT 540, 541, 542, 543      |
| Settlement Confirmations           | MT 544, 545, 546, 547      |
| Settlement Advice                  | MT 548                     |
| Triparty Agent                     | MT 527, 558, 569           |
| Corporate Actions                  | MT 564, 565, 566, 567, 568 |
| Settlement Allegement              | MT 578                     |
| Cash Statements                    | MT 940, 950                |

---

## Dependencies

- **[Prowide Core](https://github.com/prowide/prowide-core)** SRU2025-9.6.9 (the Java 8 line) — SWIFT MT parsing (Apache 2.0)
- **[FlatLaf](https://github.com/JFormDesigner/FlatLaf)** 3.7.2 — flat look and feel with dark mode (Apache 2.0)

The full transitive dependency graph (SBOM), including versions pulled in indirectly, is visible on GitHub's [Dependency graph](https://github.com/mtanalyze/mtanalyze/network/dependencies). A standalone [CycloneDX](https://cyclonedx.org/) SBOM file can be generated locally with the optional `sbom` profile:

```bash
mvn -P sbom package
```

Written to `target/bom.json`.

---

## Build from Source

**Requirements:** JDK 8+, Maven 3.9+.

```bash
git clone https://github.com/mtanalyze/mtanalyze.git
cd mtanalyze
./mvnw clean package
```

On Windows use `mvnw.cmd`. A locally installed Maven (`mvn clean package`) works as well.

The self-contained jar is produced at `target/MT-Analyze-<version>.jar`.

A local NVD vulnerability scan of all dependencies can be run with the optional `owasp` profile (requires JDK 11+ and a free [NVD API key](https://nvd.nist.gov/developers/request-an-api-key)):

```bash
mvn -P owasp verify -Dnvd.api.key=<your-key>
```

The report is written to `target/dependency-check-report.html`.

---

## Security

The application contains no network code of its own: `mvn verify` fails if the project's classes use sockets, `URLConnection`, `HttpClient`, NIO channels, DNS lookups or external processes (`forbiddenapis`, see `pom.xml`). This is a static check of our own code, not a runtime guarantee for dependencies. The only outbound action is opening documentation links in the system browser on a user click. Details on data handling, verifying a release (checksum, signature, SBOM, OWASP report) and reporting vulnerabilities are in [SECURITY.md](SECURITY.md).

---

## Contributing

Bug reports, feature requests and pull requests are welcome. Please open an [issue](https://github.com/mtanalyze/mtanalyze/issues) first to discuss larger changes.

---

## License

Copyright 2026 Ralf Michael Schwarz. Licensed under the [Apache License 2.0](LICENSE).

SWIFT is a registered trademark of S.W.I.F.T. SCRL. MT Analyze is an independent open source project and is not affiliated with S.W.I.F.T. SCRL.
