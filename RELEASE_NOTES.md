# MT Analyze v1.2.0

## Download & Run

**Requirements:** Java 17 or higher

```bash
java -jar MT-Analyze-1.2.0.jar
```

---

## Changes

MT Analyze is now a focused **viewer**: it projects SWIFT messages onto a table of line items.

**New**
- **RJE files:** Open, Append, drag & drop and Paste read RJE files (complete messages separated by `$`) with the Prowide reader.
- **Paste a bare Block 4:** you choose the message type, the header is built from a Sender and Receiver BIC that default to the Settings.
- **Sequence designators:** column headers and the Sequence column of the detail panel use the sequence names of the SWIFT specification taken from the Prowide message classes, for example `E1 95R:REAG`. Repeated sequences are numbered `E1`, `E1.2`, `E1.3`.
- **Messages without a repeating line item** (settlement instructions and confirmations MT 540-548, MT 509, 514-518, 527, 558, 565, 566, 568, 578) are shown as one row per message again.
- **File > Close** (Ctrl+W) closes the active tab; **Append...** moved to the right-click menu of the table.
- A tab is renamed after the file when you drop a file onto it.
- The Maven wrapper (`mvnw`, `mvnw.cmd`) is part of the repository.

**Fixed**
- Values with a data source scheme keep it, for example `SCOM/CH100025` of `:95R::REAG/SCOM/CH100025`.
- The *Multi-line Rows* check mark is shown in the Edit menu as well.

**Simplified**
- The Settings dialog is a single page: appearance (dark / light), Max. entries and the BIC defaults for a pasted Block 4.
- The table has no Type column and no section headers over the table and the detail panel; the close buttons of the panels are gone.

**Removed**
- Import of other formats (CSV, Name-Value, log files, plain text, Mainframe CSV) and Import Directory.
- Excel, CSV and MT export, Save, Export Message and Delete Row, so MT Analyze never changes your data.
- Validate SWIFT File, Attach Block 5, Generate MT 54x Settlement Confirmation, Reference Search and the AND/OR filter mode.
- Saved detail filters, the User Dictionary, Add to Dictionary and the Power User mode.
- Apache POI and its dependencies; the themes IntelliJ and Darcula (Light and Dark remain).

---

# Older Releases

- **v1.1.1** — MT column pinned as the leftmost column; Save renames the tab; fixed a NullPointerException while parsing certain SWIFT messages.
- **v1.1.0** — Multiple documents as tabs: each tab is an independent workspace with its own Entries table, filters, column layout and Detail panel.
- **v1.0.18** — MT 530, MT 564-569 corporate actions and transaction processing support; log import MT type filter now accepts numeric ranges.
- **v1.0.17** — MT 578 Settlement Allegement support.
- **v1.0.16** — Optional OWASP dependency-check Maven profile; FlatLaf, Apache POI and log4j-api dependency updates.
- **v1.0.15** — Settings dialog now holds all config (mtanalyze.properties removed); restored Excel export.
- **v1.0.14** — MT 564 Corporate Action Notification support; fixed off-screen window position restore.
- **v1.0.13** — Name-Value import recognizes the short `5R` tag form for 95R (Party Identification).
- **v1.0.12** — MT 537 Statement of Pending Transactions support; fixed MT 535 auto-detection.
- **v1.0.11** — Added Hide Empty Columns; documented building from source with Maven and Maven Central releases.
- **v1.0.9** — PSET directory lookup, Export Visible MT Messages, Column Chooser Select All/None per group.
- **v1.0.8** — New application icon.
- **v1.0.7** — Copy Table in Diff View.
- **v1.0.6** — Better truncated-message recovery, fixed large single-column CSV import, combined filter OR mode across both filter rows.
- **v1.0.5** — Removed Excel export.
- **v1.0.4** — Truncated message recovery; large CSV file streaming with progress and cancel.
- **v1.0.3** — Generate MT 54x confirmation from MT 536; drag & drop appends; log file streaming with MT type filter; performance improvements.
- **v1.0.2** — Validate SWIFT File, Attach Block 5, parser log notifications.
- **v1.0.1** — Entry notes; user dictionary as Excel-editable CSV.
- **v1.0.0** — Initial public release.
