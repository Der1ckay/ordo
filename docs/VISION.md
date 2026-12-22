# Ordo – Vision

Ordo wird die eine App für alles, was man auf dem Handy mit Dateien und Medien macht: sicher, ohne Werbung, ohne
Tracking, Open Source (GPL-3.0). Was auf dem Gerät geht, bleibt auf dem Gerät; Cloud nur, wenn man sie für eine Aktion
ausdrücklich wählt.

Der laufende Stand steht in der [Roadmap](ROADMAP.md), die automatisch aus den GitHub-Meilensteinen entsteht. Hier
steht nur das Ziel. Die Recherche zu jedem Modul steht im [Index der Modulpläne](research/README.md).

## Versionsplan

- **1.0.x** – Fehler beheben und härten.
- **Jede Minor-Version ist ein eigenes großes Projekt.** Es dauert so lange, wie es dauert (auch einen Monat), und
  kommt erst, wenn es auf dem Niveau der besten Apps seiner Art ist. Bestehende Open-Source-Bausteine mit passender
  Lizenz werden genutzt, wo sie die beste Lösung sind.
- **Jedes Modul ist gleich ehrgeizig.** Kein Modul gilt als klein: Jede Zeile der Tabelle verlangt das Niveau der
  besten Apps ihrer Art, mit demselben Maßstab für Tests und Messung.
- **2.0.0** – alles auf 100 %: jede Logik vollständig getestet, alle Geräte- und Formatprüfungen über Wochen grün,
  keine offenen Fehler. Danach wird die Optik weiterentwickelt; mit ihr erscheint Ordo 2.0.

| Version | Projekt | Anspruch |
|---|---|---|
| 1.1.0 | **[Ordo Bilder](research/1.1-bilder.md)** | Fotostudio auf Augenhöhe mit Lightroom Mobile, Snapseed und der Samsung-Galerie: Galerie, Alben, Zeitleiste, Suche, RAW, HEIC, AVIF und JPEG XL, nicht-destruktive Bearbeitung, KI auf dem Gerät |
| 1.2.0 | **[PDF](research/1.2-pdf.md)** | Augenhöhe mit Acrobat und Xodo, ohne Abo: lesen, suchen, markieren, Formulare, Unterschrift, Zusammenfügen, Komprimieren, Passwort, KI-Zusammenfassung auf dem Gerät |
| 1.3.0 | **[Notizen & Editor](research/1.3-notizen-editor.md)** | Augenhöhe mit Samsung Notes, Obsidian und Markor: Stift, Markdown mit Vorschau, Notizen mit Anhängen, Code- und JSON-Editor, Vergleich, große Dateien, KI zum Schreiben |
| 1.4.0 | **[Scanner](research/1.4-scanner.md)** | Augenhöhe mit Adobe Scan und der Lücke nach Microsoft Lens: Kanten, Perspektive, Säubern, mehrseitige PDFs, Texterkennung offline, QR und Barcodes |
| 1.5.0 | **[Rekorder](research/1.5-rekorder.md)** | Augenhöhe mit Google Recorder, Samsung Voice Recorder und Otter: hochwertige Aufnahme, Marken, Schnitt, Mitschrift und Zusammenfassung vollständig auf dem Gerät |
| 1.6.0 | **[Browser](research/1.6-browser.md)** | Augenhöhe mit Brave, Firefox Focus und Samsung Internet: Privatmodus, Tracker- und Werbeblocker, Lesemodus, Downloads direkt in Ordo, Medien in Ordos eigenen Betrachtern |
| 1.7.0 | **[Ordo Bridge (MCP)](research/1.7-bridge.md)** | KI-Agenten (Claude Code, Codex, andere) lesen und ändern Dateien über WLAN, sicherer als jede Fernsteuerung: Kopplung mit Code, Freigabe am Handy, Papierkorb, Protokoll, siehe unten |
| 1.8.0 | **[Ordo Desktop](research/1.8-desktop.md)** | Augenhöhe mit KDE Connect und Phone Link: Dateien verwalten, Handy live sehen (mit Freigabe), Brücke für Agenten, für Windows (.exe), Linux und macOS, ohne Konto |
| 2.0.0 | **Alles auf 100 % + neue Optik** | |
| 3.0.0 | **[Ordo Schutz](research/3.0-schutz.md)** | Schutz für Eltern und Menschen, die neu mit dem Handy sind: Malware- und APK-Scanner, Stalkerware-Erkennung, Betrugs- und Phishing-Warnungen, Berechtigungsprüfung, Raumcheck auf versteckte Kameras, einfacher Modus, Familienhilfe über die Bridge |

## KI überall, wo sie hilft

KI kommt in jedes Modul, wo sie einem Menschen konkret hilft: Freistellen, Texterkennung, Zusammenfassung, Mitschrift,
Schutzwarnungen. Die Modelle laufen auf dem Gerät, werden erst bei Bedarf geladen und teilen sich Laufzeiten, wo
Module dasselbe brauchen. Cloud-KI gibt es nur für eine Aktion, die man ausdrücklich wählt und vorher sieht. Die
gemeinsamen Modelle, Ladewege und Messregeln stehen im [KI-Gesamtplan](research/ki-gesamtplan.md).

## Sicherheit der Bridge

Kein Agent bekommt „alles“:

1. Kopplung nur mit einem Code, der auf dem Handy angezeigt wird.
2. Erst nur lesen (auflisten, suchen, ansehen).
3. Jede Änderung braucht eine Bestätigung auf dem Handy.
4. Löschen geht nur in den Papierkorb und ist umkehrbar.
5. Jede Aktion steht in einem sichtbaren Protokoll.
6. Ein Tipp trennt die Verbindung.
