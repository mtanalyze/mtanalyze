# MT Analyze

[English](README.md) | **Deutsch**

[![Release Build](https://github.com/mtanalyze/mtanalyze/actions/workflows/release.yml/badge.svg)](https://github.com/mtanalyze/mtanalyze/actions/workflows/release.yml)
[![Maven Central](https://img.shields.io/maven-central/v/com.mtanalyze/mtanalyze)](https://central.sonatype.com/artifact/com.mtanalyze/mtanalyze)
[![Quality gate status](https://sonarcloud.io/api/project_badges/measure?project=mtanalyze_mtanalyze2&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=mtanalyze_mtanalyze2)

Ein Open-Source-Desktop-Werkzeug zum Anzeigen von SWIFT-MT-Dateien.

![MT Analyze Screenshot](doc/images/gui.gif)

## Funktionen

- **Eine Tabelle für alle Positionen** — mehrere Dateien in Tabs öffnen, jeder mit eigenen Filtern, eigenem Spaltenlayout und eigenem Detailbereich. Ein Tab trägt den Namen seiner Datei, auch nachdem eine Datei auf ihn gezogen wurde.
- **Sequenzbezeichnungen aus der SWIFT-Spezifikation** — Spalten und Detailzeilen verwenden die Sequenznamen des Nachrichtentyps (`A`, `A1`, `B1a`, `E1` ...), entnommen aus den Nachrichtenklassen von Prowide.
- **Bedeutung der Felder auf einen Blick** — Tooltips erklären Tags, Qualifier, Komponenten und Qualifier-Werte mit der Beschreibung aus ISO 15022.
- **Filter** — Auswahllisten der Werte pro Spalte.
- **Detailbereich** — Tags und Komponenten der ausgewählten Position, Quelltext und ein Protokoll der Meldungen.
- **SWIFT-Dateien mit oder ohne Header** — SWIFT-Dateien mit Header öffnen oder hineinziehen, oder eine SWIFT-Datei ohne Header einfügen: Ihr Header entsteht aus Nachrichtentyp, Richtung (Input oder Output) sowie Sender- und Empfänger-BIC, ausgewählt aus einer BIC-Liste in den Einstellungen.
- **Kopieren nach Excel** — die sichtbare Tabelle tabulatorgetrennt kopieren, mit Zahlen im Dezimaltrennzeichen Ihres Excel.
- **Beträge und Stückzahlen maskieren** — jede Ziffer in den Feldern 19x und 36x aller Nachrichten eines Tabs durch 9 ersetzen, zum Beispiel um Testdaten weiterzugeben.
- **Deutsch und Englisch** — die Sprache der Oberfläche in den Einstellungen wählen.

---

## Erste Schritte

MT Analyze ist eine einzige, eigenständige JAR-Datei — keine Installation, keine Administratorrechte.

1. Die neueste `MT-Analyze-v<version>.jar` unter [Releases](https://github.com/mtanalyze/mtanalyze/releases) herunterladen.
2. Doppelklicken oder ausführen:

```bash
java -jar MT-Analyze-v<version>.jar
```

## Unterstützte MT-Typen

| Gruppe                                | MT-Typen                   |
|---------------------------------------|----------------------------|
| Kauf- und Verkaufsaufträge            | MT 502                     |
| Handelsbestätigungen und Allegements  | MT 509, 514, 515, 517, 518 |
| Transaktionsverarbeitung              | MT 530                     |
| Wertpapieraufstellungen               | MT 535, 536, 537           |
| Abwicklungsaufträge                   | MT 540, 541, 542, 543      |
| Abwicklungsbestätigungen              | MT 544, 545, 546, 547      |
| Abwicklungsstatus                     | MT 548                     |
| Triparty Agent                        | MT 527, 558, 569           |
| Kapitalmaßnahmen                      | MT 564, 565, 566, 567, 568 |
| Abwicklungs-Allegements               | MT 578                     |
| Kontoauszüge                          | MT 940, 950                |

---

## Abhängigkeiten

- **[Prowide Core](https://github.com/prowide/prowide-core)** SRU2025-9.6.9 (die Java-8-Linie) — Parsen von SWIFT MT (Apache 2.0)
- **[FlatLaf](https://github.com/JFormDesigner/FlatLaf)** 3.7.2 — flaches Look and Feel mit dunklem Design (Apache 2.0)

Der vollständige transitive Abhängigkeitsgraph (SBOM), einschließlich indirekt eingebundener Versionen, ist im [Dependency graph](https://github.com/mtanalyze/mtanalyze/network/dependencies) von GitHub einsehbar. Eine eigenständige [CycloneDX](https://cyclonedx.org/)-SBOM-Datei lässt sich lokal mit dem optionalen Profil `sbom` erzeugen:

```bash
mvn -P sbom package
```

Sie wird nach `target/bom.json` geschrieben.

---

## Aus dem Quellcode bauen

**Voraussetzungen:** JDK 8+, Maven 3.9+.

```bash
git clone https://github.com/mtanalyze/mtanalyze.git
cd mtanalyze
./mvnw clean package
```

Unter Windows `mvnw.cmd` verwenden. Ein lokal installiertes Maven (`mvn clean package`) funktioniert ebenso.

Die eigenständige JAR-Datei entsteht unter `target/MT-Analyze-<version>.jar`.

Eine lokale NVD-Schwachstellenprüfung aller Abhängigkeiten lässt sich mit dem optionalen Profil `owasp` ausführen (erfordert JDK 11+ und einen kostenlosen [NVD API Key](https://nvd.nist.gov/developers/request-an-api-key)):

```bash
mvn -P owasp verify -Dnvd.api.key=<your-key>
```

Der Bericht wird nach `target/dependency-check-report.html` geschrieben.

---

## Sicherheit

Die Anwendung enthält keinen eigenen Netzwerkcode: `mvn verify` schlägt fehl, wenn Klassen des Projekts Sockets, `URLConnection`, `HttpClient`, NIO-Channels, DNS-Abfragen oder externe Prozesse verwenden (`forbiddenapis`, siehe `pom.xml`). Das ist eine statische Prüfung des eigenen Codes, keine Laufzeitgarantie für Abhängigkeiten. Die einzige ausgehende Aktion ist das Öffnen von Dokumentationslinks im System-Browser auf Klick des Benutzers. Details zur Datenverarbeitung, zur Prüfung eines Releases (Prüfsumme, Signatur, SBOM, OWASP-Bericht) und zur Meldung von Schwachstellen stehen in [SECURITY.md](SECURITY.md).

---

## Mitwirken

Fehlermeldungen, Wünsche und Pull Requests sind willkommen. Bitte für größere Änderungen zuerst ein [Issue](https://github.com/mtanalyze/mtanalyze/issues) eröffnen.

---

## Lizenz

Copyright 2026 Ralf Michael Schwarz. Lizenziert unter der [Apache License 2.0](LICENSE).

SWIFT ist eine eingetragene Marke der S.W.I.F.T. SCRL. MT Analyze ist ein unabhängiges Open-Source-Projekt und steht in keiner Verbindung zur S.W.I.F.T. SCRL.
