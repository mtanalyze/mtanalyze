# MT Analyze

[![Release Build](https://github.com/mtanalyze/mtanalyze/actions/workflows/release.yml/badge.svg)](https://github.com/mtanalyze/mtanalyze/actions/workflows/release.yml)
[![Maven Central](https://img.shields.io/maven-central/v/com.mtanalyze/mtanalyze)](https://central.sonatype.com/artifact/com.mtanalyze/mtanalyze)
[![Quality gate status](https://sonarcloud.io/api/project_badges/measure?project=mtanalyze_mtanalyze2&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=mtanalyze_mtanalyze2)

An open-source desktop tool for viewing SWIFT MT files. Load RJE files into one table of line items and see the ISO 15022 meaning of every field.

![MT Analyze screenshot](doc/images/gui.png)

## Features

- **One table for all line items** — open several files in tabs, each with its own filters, column layout and detail panel. A tab is named after its file, also after dropping a file onto it.
- **Sequence designators from the SWIFT specification** — columns and detail rows use the sequence names of the message type (`A`, `A1`, `B1a`, `E1` ...), taken from the Prowide message classes.
- **Field meaning at a glance** — tooltips explain tags, qualifiers, components and qualifier values with the ISO 15022 description.
- **Filters** — dropdown value lists per column.
- **MT 537 from MT 548** — select one or more MT 548, then right-click > **Create MT 537**. The statement of pending transactions opens in a new tab, one per sender, receiver and safekeeping account. Penalties and additional information are not taken over, and the result is not validated against the SWIFT message rules.
- **MT 565 from MT 564** — right-click an option row of an MT 564 > **Create MT 565**. You confirm the safekeeping account and the quantity (prefilled with the eligible balance, if given); the instruction opens in a new tab. It is not validated against the SWIFT message rules either.
- **MT 567 from MT 565** — right-click an MT 565 > **Create MT 567**. You choose the status (accepted, pending, rejected or another code) and its reason; the status advice opens in a new tab, also without validation against the SWIFT message rules.
- **Detail panel** — Tags and Components of the selected line item, Source text, and a Notifications log.
- **Dark and light theme** — switch in Settings.

---

## Getting Started

**Requirements:** Java 8 or higher for [release v1.0.13](https://github.com/mtanalyze/mtanalyze/releases/tag/v1.0.13) and for builds from the current source. Release v1.2.0 and the Maven Central jar require Java 17.

MT Analyze is a single self-contained JAR — no installation, no admin rights.

1. Download the latest `MT-Analyze-v<version>.jar` from [Releases](https://github.com/mtanalyze/mtanalyze/releases).
2. Double-click it, or run:

```bash
java -jar MT-Analyze-v<version>.jar
```

*(Optional)* Each [Releases](https://github.com/mtanalyze/mtanalyze/releases) page shows a SHA256 digest next to the JAR asset, if you'd like to verify the download — compare it against the output of:

```bash
sha256sum MT-Analyze-v<version>.jar
```
```powershell
Get-FileHash MT-Analyze-v<version>.jar -Algorithm SHA256
```

## Working with Files

### What is an RJE file?

RJE (Remote Job Entry) is the plain text file format SWIFT interfaces use to import and export FIN messages in bulk, for example a daily batch of statements from a custodian. A file holds one or more complete messages, separated by `$`. Each message consists of the usual blocks: `{1:...}` basic header (sender BIC), `{2:...}` application header (message type, receiver), optional `{3:...}` user header, `{4:` ... `-}` text block with the fields, and optional `{5:...}` trailer.

```
{1:F01BANKDEFFAXXX0000000000}{2:I536BANKCHZZXXXXN}{4:
:16R:GENL
:20C::SEME//REF123
...
-}$
```

### What is Block 4?

Block 4 is the text block of a message, `{4:` ... `-}`, and holds its business content: one field per line (`:tag:content`), grouped into sequences by `:16R:` / `:16S:`. The other blocks are the FIN envelope (routing, priority, checksum). Message specifications therefore show only Block 4. For the securities messages, ISO 15022 defines the syntax and semantics of this content: field formats, qualifiers, data source schemes and sequence structure. The envelope is defined by SWIFT's FIN documentation, not by ISO 15022. The MT 940 and 950 cash statements are not ISO 15022 messages but use the same Block 4 layout with plain tags. The message definitions are published in the SWIFT [Standards MT publications](https://www2.swift.com/knowledgecentre/products/Standards%20MT/publications), for example the [Standards Release 2025 publication](https://www2.swift.com/knowledgecentre/publications/us5u_20250718/2.0). For ISO 15022 itself, [iso20022.org](https://www.iso20022.org/welcome-iso-15022) is a good starting point.

### Loading files

MT Analyze reads **RJE files**: complete SWIFT messages separated by `$`. Each repeating line item sequence of a statement (for example one `TRAN` of an MT 536) becomes one row of the table. Messages without such a sequence, such as settlement instructions and confirmations, are shown as a single row.

| Action                 | How                                                                                                                                          |
|------------------------|----------------------------------------------------------------------------------------------------------------------------------------------|
| Load into a new tab    | **File > Open...**                                                                                                                           |
| Add to the current tab | Right-click > **Append...**, or drag RJE files onto the table (the tab is renamed after the file)                                            |
| Add pasted text        | **Ctrl+V** or right-click > **Paste** (RJE text or a bare Block 4; you confirm the message type and the BICs, which default to the Settings) |

### Reading the table

Each column header is the sequence, the tag and the qualifier of a field, for example `E1 95R:REAG` for the field `:95R::REAG/...` in sequence E1 (settlement parties) of an MT 547. The same field can occur in several occurrences of a repeating sequence, so the detail panel numbers them: `E1`, `E1.2`, `E1.3`. The value is shown without the qualifier, but with a data source scheme such as `SCOM/CH100025`.

Press **F1** in the application for the full list of shortcuts, filters and context menus.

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

Statements (MT 530, 535, 536, 537, 564, 567, 569, 940, 950) show one row per line item. All other types listed above have no repeating line item and are shown as a single row per message. Other messages with a `TRAN` sequence are shown as well. All other message types are skipped and reported in the Notifications panel.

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

## Use it from Maven Central

MT Analyze is published on [Maven Central](https://central.sonatype.com/artifact/com.mtanalyze/mtanalyze) — GPG-signed and validated by Sonatype's Central Publisher, so you can pull the jar straight from Central instead of trusting a random download link. The latest version on Central is 1.2.0, which requires Java 17. For a Java 8 jar, download v1.0.13 from [Releases](https://github.com/mtanalyze/mtanalyze/releases).

```bash
mvn org.apache.maven.plugins:maven-dependency-plugin:3.6.1:copy \
  -Dartifact=com.mtanalyze:mtanalyze:1.2.0:jar:all \
  -DoutputDirectory=.

java -jar mtanalyze-1.2.0-all.jar
```

---

## Contributing

Bug reports, feature requests and pull requests are welcome. Please open an [issue](https://github.com/mtanalyze/mtanalyze/issues) first to discuss larger changes.

---

## License

Copyright 2026 Ralf Michael Schwarz. Licensed under the [Apache License 2.0](LICENSE).

SWIFT is a registered trademark of S.W.I.F.T. SCRL. MT Analyze is an independent open source project and is not affiliated with S.W.I.F.T. SCRL.
