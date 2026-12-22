# Ordo 1.3 – Notizen & Editor: Recherche (Stand 11.12.2026)

Ziel laut VISION.md (Version 1.3.0, „Notizen & Editor“): Markdown mit Vorschau, Notizen mit Listen und Anhängen, Code-Editor mit Hervorhebung, JSON/YAML/XML prüfen und formatieren, Vergleich, große Dateien; KI zum Schreiben, Erklären, Umwandeln. Auftrag ergänzt: Samsung-Notes-Niveau mit Stift-Handschrift, PDF-Annotation, Sprachnotizen, Ordner/Tags, Vorlagen, Sperre; Obsidian- und Markor-Niveau für Markdown; Code-/JSON-Editor mit Abfrage (Query), Diff und riesigen Dateien.

Quelle Vision: `docs/VISION.md` (Zeile 23).
Vorarbeit: `docs/MEDIEN-RECHERCHE.md`, Anhang B, Abschnitt 4 (Text- und Code-Editor) und Abschnitt 3 (Markdown). Dort getroffene Entscheidung (Belkis, 16.11.2026): Markdown lesen mit gepflegtem Renderer, schreiben mit Sora Editor, Strukturbetrachter für JSON/YAML/TOML/XML/CSV/SQLite.

**Belegstatus:** „geprüft“ = Quelle selbst abgerufen. „übernommen“ = aus MEDIEN-RECHERCHE.md, dort mit Quelle belegt, hier nicht erneut abgerufen. „Suchausschnitt“ = nur Treffer-Text einer Suche gelesen. „nicht belegt“ = keine Primärquelle gefunden.

---

## 0. Ist-Stand im Repo (read-only gelesen)

- `app/src/main/java/me/zhanghai/android/files/viewer/text/TextEditorFragment.kt` (317 Zeilen) und `TextEditorActivity.kt` (287), `TextEditorViewModel.kt` (231): ein Texteditor mit `binding.textEdit` (Ansicht über EditText-Zustand gesichert). Keine Syntax-Hervorhebung, keine Vorschau, kein Undo über den Editor hinaus geprüft.
- `ai/`-Paket mit `CommandEngine`, `CommandPlanner`, `CommandNet*` (Befehlsinterpretation der KI-Leiste). Für den Editor ist das die vorhandene Stelle für KI-Befehle; Tiefe nicht geprüft.
- `llm/`-Modul mit vendortem llama.cpp, Modell `Qwen3.5-4B-Q4_0.gguf` (siehe Recherche 1.2).

---

## 1. Marktführer: Funktionsinventar

### 1.1 Samsung Notes (Handschrift, Diktat, Vorlagen)
- **Handschrift:** S-Pen-Schreiben, nachträglich bearbeitbar, in Text umwandelbar („Clean up handwriting“ → „Convert to text“). https://www.samsung.com/us/support/answer/ANS10001384/ (geprüft) · https://ushl.samsung.com/us/support/answer/ANS10000941 (Suchausschnitt; Verbesserung ab One UI 6.1)
- **Sprache:** „Speech-to-text“ bei Aufnahmen; Text unter „Transcript“, Zusammenfassung über „Summary“. https://www.samsung.com/us/support/answer/ANS10001384/ (geprüft)
- **Notiz-Assistent (Galaxy AI):** automatische Formatierung (Überschriften, Listen, Besprechungsnotiz) und Zusammenfassung; braucht Samsung-Konto und Internet, 200–4000 Zeichen. https://ushl.samsung.com/us/support/answer/ANS10000941 (Suchausschnitt)
- **PDF:** importieren, zeichnen und annotieren; PDF-Text bleibt unbearbeitbar. https://www.samsung.com/us/support/answer/ANS10001384/ (geprüft)
- **Ordner und Vorlagen:** Verschieben in Ordner; Seitenstile „Einzelseiten“ und „Unendliche Scroll-Seite“; gleiche Vorlage für verwandte Notizen. Tags nicht erwähnt. https://www.samsung.com/us/support/answer/ANS10001384/ (geprüft)
- **Sperre:** Passwort pro Notiz (Samsung-Konto nötig); Biometrie nicht erwähnt. https://www.samsung.com/us/support/answer/ANS10001384/ (geprüft)
- **Sync und Export:** Samsung Cloud (WLAN oder Mobil), OneNote; Export PDF, Word, PowerPoint, Bild, Text. https://www.samsung.com/us/support/answer/ANS10001384/ (geprüft)

### 1.2 GoodNotes (Vergleich Handschrift)
- Suche in Handschrift, Umwandlung in Text, Audio-Notizen synchron zum Schreiben, PDF-/Word-Annotation, KI-Transkription und Live-Zusammenfassung für Meetings (App-Store-Beschreibung). https://apps.apple.com/us/app/goodnotes-ai-notes-docs-pdf/id1444383602 (Suchausschnitt)
- Rechtschreibprüfung für Handschrift mit lokalem Neural Engine (Start 2023; Sprachen Englisch, Spanisch, Deutsch, Niederländisch). https://macrumors.com/2023/08/09/goodnotes-6-ai-powered-handwriting-spellcheck (Suchausschnitt; Stand heute nicht geprüft)
- Preis 2023: 9,99 $/Jahr oder 29,99 $ einmalig (Suchausschnitt, veraltet möglich).

### 1.3 Obsidian (Markdown-Vorbild)
- Mobil: Werkzeugleiste unten, Navigationsleiste (zurück, vor, neue Notiz oder Suche, Tabs, „Open“-Menü als Ersatz für das Desktop-Band), Quick Action per Herunterziehen. https://obsidian.md/help/mobile (geprüft)
- Android-Besonderheiten: Widgets, Schnelleinstellungen, Verknüpfungen; Speicherort wählbar; bei App-Speicher löscht Deinstallation die Notizen. https://obsidian.md/help/android (Suchausschnitt)
- Zum Mobil-Umfang (Markdown-Eigenschaften, Canvas, Plugins, Verschlüsselung) macht die Hilfeseite **keine Aussage**. https://obsidian.md/help/mobile (geprüft)
- Lizenz: Die Nutzungsbedingungen sagen, die Software werde „licensed and not sold“ und alle Rechte blieben beim Anbieter; Open-Source-Komponenten sind gesondert genannt. Kein Quellcode-Nachweis für den Kern. Persönliche Nutzung ist kostenlos (https://www.obsidian.md/license, Suchausschnitt). Behandlung als proprietär ist daher eine Schlussfolgerung, kein Zitat.
- Änderung 02.12.2026: native Buttons, Menüs und Suchfelder auf Android 12+ (https://obsidian.md/changelog/2026-12-02-mobile-v1.16.0/, Suchausschnitt).

### 1.4 Markor (Open-Source-Notizen, Markdown, todo.txt)
- Markdown-Vorschau mit anklickbaren Kontrollkästchen; todo.txt; Syntax-Hervorhebung für Markdown, todo.txt, Zim, CSV, ICS, INI, JSON, TOML, VCF, YAML; Suchen und Ersetzen mit Regex; Export HTML/PDF; AES256-Verschlüsselung des Textes (ohne Anhänge), Passwort; kein App-Schloss; offline, ohne Werbung; Autospeichern mit Rückgängig. https://raw.githubusercontent.com/gsantner/markor/master/README.md (geprüft)
- **Lizenz: Apache-2.0** (LICENSE.txt geprüft, „Copyright 2017-2025 Gregor Santner“). GitHub-API zeigt NOASSERTION; die Datei ist eindeutig Apache. https://raw.githubusercontent.com/gsantner/markor/master/LICENSE.txt (geprüft)
- Stand: Push 07.12.2026, 6563 Sterne. https://api.github.com/repos/gsantner/markor (geprüft)

### 1.5 Acode (Code-Editor auf Android)
- Lizenz **MIT** (geprüft), Push 10.12.2026, 8128 Sterne. https://api.github.com/repos/Acode-Foundation/Acode (geprüft)
- Funktionsliste des Editors: **nicht belegt** (nicht abgerufen). Als Vergleich für Editor-Funktionen vorgesehen.

### 1.6 Textformate, Diff, Abfrage (JSON/YAML/XML)
- Feature-Umfang der Marktführer in diesem Bereich: **nicht belegt**. Die Vorarbeit (MEDIEN-RECHERCHE.md) nennt die Strukturbetrachter-Idee, aber keine Konkurrenz-Liste.
- Abfragesprache jq-kompatibel: **jaq**, MIT, Push 10.12.2026, „a jq clone focussed on correctness, speed, and simplicity“. https://api.github.com/repos/01mf02/jaq (geprüft)

---

## 2. Killer-Features (Vorschlag)

1. **Handschrift lokal in Text und durchsuchbar.** Samsung Notes und GoodNotes machen das mit eigenen Modellen oder Cloud-Anteilen. Ordo: Umwandlung auf dem Gerät, Ergebnis als Suchindex. Stand der Machbarkeit: siehe 3.3 (offen).
2. **Sprachnotizen, lokal transkribiert.** Samsung-Notes-Transkription läuft mit Galaxy AI, braucht Konto und Internet (1.1). Ordo: Whisper oder Moonshine auf dem Gerät, ohne Konto.
3. **Ein Editor für Markdown, Code und Daten.** Markor deckt Markdown plus Datenformate ab, ohne Abfrage und ohne Diff. Ordo kombiniert Editor, Vorschau, Strukturbaum und Vergleich in einer App.
4. **Semantische Suche über alle Notizen**, lokal (Einbettungsmodell plus FTS5). Weder Samsung-Hilfe noch Obsidian-Mobilhilfe nennen semantische Suche; ob Wettbewerber sie haben, ist nicht belegt.
5. **Notizen-Sperre mit Schlüsselspeicher und Biometrie** pro Notiz. Samsung: Passwort mit Konto (1.1); Markor: Passwort ohne Biometrie (1.4). Ordo kann Android-Keystore-Schlüssel mit Biometrie oder Gerätecode koppeln (Android-Doku, siehe 3.4).
6. **KI-Befehle mit Grammatik-Zwang für JSON.** llama.cpp kann Ausgaben über GBNF-Grammatiken oder JSON-Schema einschränken (https://raw.githubusercontent.com/ggml-org/llama.cpp/master/grammars/README.md, geprüft). Damit ist „JSON reparieren“ mit gültigem Ergebnis erreichbar; die Qualität auf Qwen3.5-4B ist nicht gemessen.

---

## 3. Open-Source-Bausteine

### 3.1 Editor, Markdown, Syntax

| Baustein | Lizenz | GPL-3.0 | Größe / Stand | Quelle |
|---|---|---|---|---|
| Sora Editor 0.24.7 | LGPL-2.1 (README geprüft) | ja (LGPL-2.1 mit GPL-3 kompatibel, übernommen aus MEDIEN-RECHERCHE) | Kern-AAR 0,8 MB (übernommen); README: „Work In Progress“, „still developing slowly“ (geprüft) | https://github.com/Rosemoe/sora-editor (geprüft); https://api.github.com/repos/Rosemoe/sora-editor (Abruf 403, nicht geprüft) |
| TextMate- und TreeSitter-Module in Sora | im Repo genannt (geprüft) | wie Sora | – | https://github.com/Rosemoe/sora-editor (geprüft) |
| tree-sitter (Kern) | MIT (geprüft) | ja | Push 10.12.2026 | https://api.github.com/repos/tree-sitter/tree-sitter (geprüft) |
| CodeView 1.3.9 | MIT (übernommen) | ja | letzter Release 30.12.2023 (übernommen) | https://api.github.com/repos/AmrDeveloper/CodeView/releases (übernommen) |
| Markwon 4.6.2 (View-nativ) | Apache-2.0 (übernommen) | ja | letzter Release 08.02.2021, Push 17.04.2024 (übernommen) | https://api.github.com/repos/noties/Markwon (übernommen) |
| commonmark-java 0.32.0 | BSD-2 (übernommen) | ja | Release 01.11.2026 (übernommen) | https://api.github.com/repos/commonmark/commonmark-java/releases (übernommen) |
| mikepenz multiplatform-markdown-renderer 0.46.0 (Compose) | Apache-2.0 (übernommen) | ja | 13.10.2026 (übernommen) | https://github.com/mikepenz/multiplatform-markdown-renderer (übernommen) |
| Markor (als Referenz, Code nicht übernehmen) | Apache-2.0 (geprüft) | ja | 6563 Sterne (geprüft) | s. 1.4 |
| Acode (als Referenz) | MIT (geprüft) | ja | 8128 Sterne (geprüft) | s. 1.5 |

Befund: Sora ist die einzige belegte LGPL-Option mit Syntax-Hervorhebung auf TreeSitter-Basis; seine Eigenbeschreibung „Work In Progress“ ist das größte Risiko. Für Markdown-Vorschau mit gepflegtem Renderer bleibt Compose (mikepenz) die Wahl, wie in MEDIEN-RECHERCHE empfohlen. Markwon ist seit 2021 ohne Release.

### 3.2 Stift, Handschrift und Eingabe

- **Jetpack Ink** (androidx.ink): Stable 1.0.0 seit 17.12.2025; 1.1.0-alpha13 vom 02.12.2026 (geprüft: https://developer.android.com/jetpack/androidx/releases/ink). Enthält Stift-Rendering, Teilstrich-Radierer (experimentell seit 1.1.0-alpha05), Serialisierung von Strichen (`StrokeInputBatch`, seit 1.0.0-alpha03; Speicherersparnis laut Release-Notes) und Compose- sowie View-Varianten (`InProgressStrokesView`, laut 1.0.0-alpha01-Notes). **Lizenz Apache-2.0**: die androidx-Lizenzdatei ist geprüft (https://raw.githubusercontent.com/androidx/androidx/androidx-main/LICENSE.txt).
- **Input-Motion-Prediction** (androidx.input): 1.0.1 vom 04.11.2026, minSdk 23, sagt Stift-Positionen voraus, um die Latenz zu senken (geprüft: https://developer.android.com/jetpack/androidx/releases/input). Die Doku nennt keine Latenzwerte.
- **Android-14-Stift-Handschrift**: Ab API 34 schreibt man mit dem Stift in jedes Textfeld; `EditText` ist standardmäßig aktiv, Passwortfelder nicht; für eigene Editoren `InputMethodManager.startStylusHandwriting()` (laut Suchausschnitt der Custom-Editor-Seite, nicht abgerufen); Zeichenflächen mit Textfeld darüber per `setAutoHandwritingEnabled(false)` abschalten (https://developer.android.com/develop/ui/views/touch-and-input/stylus-input/stylus-input-in-text-fields, geprüft).
- **Hinweis Test:** Stiftsimulation per `persist.debug.input.simulate_stylus_with_touch` (Android 14) oder `debug.input.simulate_stylus_with_touch` (Android 15+), Gboard-Beta für Geräte ohne Stift (gleiche Seite, geprüft).

### 3.3 Handschrift-Erkennung (HWR)

- **ML Kit Digital Ink Recognition** (Google): On-device, Modelle je Sprache etwa 20 MB, Android API 23, „hunderte Sprachen“ (https://developers.google.com/ml-kit/vision/digital-ink-recognition/android, geprüft). **Lizenzrisiko**: Die ML-Kit-Bedingungen behandeln Modelle als „related software“ und verbieten Extraktion und Reverse-Engineering (https://developers.google.com/ml-kit/terms, geprüft). Ob Modellweitergabe unter GPL-3.0 damit kollidiert, ist offen.
- **Open-Source-HWR-Modell mit klarer Lizenz und Telefongröße: nicht belegt.** Der Suchtreffer „Fast multi-language LSTM-based online handwriting recognition“ (arXiv 1902.10525, Google, Bézier-Eingabe, IAM-OnDB-Stand der Kunst) ist ein Serverprojekt (Suchausschnitt, nicht abgerufen). Der Datensatz IAM-OnDB ist nicht lizenzgeprüft.
- **Folge:** Phase 1 mit ML Kit prüfen (Lizenzentscheidung nötig), Phase 2: eigenes Modell trainieren, dann Datenlizenz klären. Nicht ohne Entscheidung einbauen.

### 3.4 Sprache zu Text

| Baustein | Lizenz | Größe | Geschwindigkeit | Quelle |
|---|---|---|---|---|
| whisper.cpp | MIT (geprüft) | Modelle: tiny 75 MiB, base 142 MiB, small 466 MiB, medium 1,5 GiB, large-v3-turbo 1,5 GiB, quantisiert large-v3-turbo-q5_0 547 MiB (geprüft) | RTF ~0,53 für tiny auf einem Adreno-620-GPU-Gerät (Hugging-Face-Diskussion, Suchausschnitt, nicht verifiziert). Ein Benchmark-Blog nennt Latenzen, ohne klare Spalten | https://api.github.com/repos/ggml-org/whisper.cpp (geprüft) · https://raw.githubusercontent.com/ggml-org/whisper.cpp/master/models/README.md (geprüft) |
| Moonshine (moonshine-ai) | MIT, aber **Ausnahme**: ältere nicht-englische Modelle unter „Moonshine Community License“ (nicht kommerziell) | „tiny 1 MB“ laut Seite (Angabe ohne Parameter) | „very low latency“, keine Zahlen (geprüft) | https://github.com/moonshine-ai/moonshine (geprüft) |

- Sprachen Moonshine STT: 10 (Englisch, Spanisch, Deutsch, Mandarin, Japanisch, Koreanisch, Vietnamesisch, Tagalog, Ukrainisch, Arabisch; geprüft). Deutsch ist dabei. Die Lizenzausnahme betrifft nicht-englische Altmodelle, also **Modellwahl genau prüfen**.
- **Zusammenfassung Aufnahme**: über Qwen3.5-4B (siehe 4).
- Berechtigung Mikrofon: Play-Richtlinie nicht geprüft (MEDIEN-RECHERCHE: „Play-Richtlinie zu GPL: nicht belegt“).

### 3.5 Sperre, Verschlüsselung, Daten

- **BiometricPrompt** (androidx.biometric): `BIOMETRIC_STRONG | DEVICE_CREDENTIAL` kombinierbar; die Kombination mit DEVICE_CREDENTIAL funktioniert nicht unter Android 10 (API 29); Schlüssel mit `setUserAuthenticationRequired(true)` im Android-Keystore binden (https://developer.android.com/identity/sign-in/biometric-auth, geprüft). Für eine Notiz-Sperre passt: Schlüssel je Notiz oder je Tresor, Entsperren per BiometricPrompt-CryptoObject.
- **SQLCipher für Android**: Lizenz nicht bestätigt (GitHub-API NOASSERTION, LICENSE-Datei 404, Abruf 403). **Nicht belegt** → vor Einsatz prüfen.
- **SQLite**: gemeinfrei („dedicated to the public domain“, https://www.sqlite.org/copyright.html, geprüft). FTS5 für Volltextsuche; in der Copyright-Seite nicht gesondert genannt.
- **sqlite-vec** (Apache-2.0, geprüft: https://api.github.com/repos/asg017/sqlite-vec); Android-Bindung nicht genannt.

### 3.6 Einbettung (semantische Suche)

- **EmbeddingGemma-300M**: 300 M Parameter, 768 Dim (Matryoshka 512/256/128), Kontext 2048, über 100 Sprachen; Lizenz **Gemma Terms of Use**, nicht Apache (https://huggingface.co/google/embeddinggemma-300m, geprüft). Gemma-Bedingungen sind vor der GPL-Verteilung zu prüfen. Dateigröße je Quantisierung: nicht belegt.
- **multilingual-e5-small** und **bge-m3**: Lizenzen nicht verifiziert (Modellseiten nicht abrufbar).
- Einbettung mit Qwen3-Embedding 4B (wie in local-models-Notiz, Ollama): zu groß für ein Telefon, nicht als Standard empfohlen (Schätzung aus Größe; nicht gemessen).

### 3.7 Übersetzung (nur falls im Editor gebraucht)

- ML Kit Translation: rund 30 MB je Sprache, über 50 Sprachen, Modelle werden automatisch geladen (https://developers.google.com/ml-kit/language/translation/android, geprüft). ML-Kit-Bedingungen wie oben.
- Opus-MT (Helsinki-NLP): Lizenzangabe Apache-2.0 in den HF-Metadaten (geprüft: https://huggingface.co/Helsinki-NLP/opus-mt-de-en); Größe nicht angegeben.
- NLLB-200-distilled-600M: **CC-BY-NC-4.0** (geprüft) → nicht kommerziell. Für eine GPL-App ohne Verkauf nicht ausgeschlossen, aber Einschränkung dokumentieren.
- Firefox-Translations-Modelle: Repo archiviert, nicht gepflegt; MPL-2.0 für das Bergamot-Projekt (geprüft: https://api.github.com/repos/browsermt/bergamot-translator).

### 3.8 KI: Laufzeit und Modell

- **llama.cpp**: MIT (geprüft). Android-Beispiel mit API 28 als Ziel, Kontext um 4096 (geprüft: https://github.com/ggml-org/llama.cpp/blob/master/docs/android.md). Ordo: minSdk 24, daher Build-Ziel für das Native-Modul prüfen.
- **Qwen3.5-4B**: Apache-2.0 (geprüft); GGUF Q4_0 2,58 GB, Q4_K_M 2,74 GB, Q8_0 4,48 GB (https://huggingface.co/unsloth/Qwen3.5-4B-GGUF, geprüft). Thinking standardmäßig an (https://huggingface.co/Qwen/Qwen3.5-4B, geprüft).
- **Geschwindigkeit auf dem Telefon: nicht belegt.** Studie Qwen3-4B auf Snapdragon 8 Gen 3 (Q4_0, llama.cpp b7588) mit Latenzen je Operator, ohne Tokens/s im Text (https://arxiv.org/html/2605.27435, geprüft). Forum-Angabe 15–30 Tokens/s für Qwen 3 4B Q4_K_M auf Snapdragon 8 Gen 2 (https://dev.to/engineeredai/run-a-local-llm-on-android-what-ram-tier-you-need-and-which-models-actually-work-2nkp, Suchausschnitt, unbelegt).
- **Messauftrag**: `llama-bench` je Gerät (Pixel, Tab), Q4_0 und Q4_K_M, Prompt 512 und 2048, 3 Läufe; Ergebnisse hier nachtragen.
- **Gemini Nano** über ML Kit GenAI Summarization (Beta, API 26, EN/JA/KO, nur über AICore, Gerät mit Gemini Nano, kein SLA, Klärung über `checkFeatureStatus()`; https://developers.google.com/ml-kit/genai/summarization/android, geprüft). Gute Option auf unterstützten Geräten, aber nicht überall und nicht Open Source; als optionaler Pfad, nicht als Grundlage.

### 3.9 Schreibfunktionen

Die KI-Funktionen (schreiben, umschreiben, erklären, JSON reparieren, Titel und Tags vorschlagen) laufen über Qwen3.5-4B mit Thinking aus. Tags über Grammatik-Zwang (JSON-Schema) bei llama.cpp (Abschnitt 2, Punkt 6). Ergebnis gilt erst nach Messung der Qualität.

---

## 4. Risiken

1. **Sora Editor ist laut eigenem README „Work In Progress“** (geprüft). Große Dateien und LSP nicht belegt. Vor Einsatz Test mit 50-MB-Datei und 500.000-Zeilen-JSON.
2. **Compose-Insel in View-App**: Markdown-Leser mit Compose (mikepenz) erhöht Größe und Build-Zeit; nicht gemessen (MEDIEN-RECHERCHE, übernommen).
3. **Handschrift-Erkennung**: Lizenzfrage bei ML Kit (3.3), kein belegtes FOSS-Modell mit Telefongröße.
4. **Moonshine-Lizenzausnahme** für nicht-englische Altmodelle (3.4). Modell mit MIT wählen.
5. **Sprachnotizen**: Aufnahme und Transkription im Hintergrund brauchen Vordergrunddienst und Berechtigung; Play-Richtlinie nicht geprüft.
6. **Sperre**: Schlüsselinvalidierung bei neuer Biometrie (`setInvalidatedByBiometricEnrollment`, geprüft in Doku); Datenverlust, wenn kein Wiederherstellungsweg existiert. Nutzer warnen.
7. **Stift**: Stift-Handschrift ist nur ab Android 14 systemweit (3.2). Auf älteren Geräten nur Ordo-eigene Erkennung.
8. **Markdown-Renderer**: Markwon seit 2021 ohne Release; mikepenz-Renderer ist Compose-abhängig.
9. **KI-Qualität und Geschwindigkeit**: nicht gemessen.
10. **Obsidian-Vergleich**: Die Funktionen auf Mobil sind nicht vollständig belegt; Aussagen über Verschlüsselung und Plugins daher nicht übernehmen.

---

## 5. Phasenplan mit prüfbaren Zielen

| Phase | Inhalt | Prüfung (Test) |
|---|---|---|
| P0 Messen | Baseline des bestehenden Texteditors; Korpus: 1 MB, 50 MB, 500 MB Textdatei; JSON 100 MB; Markdown 10.000 Zeilen | Öffnen, Scrollen, Suchen mit Zeitangaben und Peak-RAM je Datei; Entscheidung Sora ja/nein dokumentiert |
| P1 Markdown | Editor (Sora oder Erweiterung des bestehenden) mit Vorschau über Compose-Renderer; Umschalter Vorschau/Quelltext | Golden-Tests: CommonMark-Testfälle (Tabellen, Task-Listen, Code-Blöcke) rendern erwartbar; Vorschau-Screenshot Hell/Dunkel |
| P2 Code und Hervorhebung | TextMate/TreeSitter für Markdown, JSON, YAML, XML, Kotlin | Hervorhebung für je 3 Beispieldateien; Zeilen mit 10.000 Zeichen ohne Ruckeln (Messung Frames) |
| P3 Daten | JSON/YAML/XML prüfen und formatieren; Baumansicht; jaq-Abfrage | Testfälle: 20 gültige und 20 ungültige Dateien mit Fehlerposition; Format-Roundtrip identisch |
| P4 Vergleich | Diff zweier Dateien (diff-match-patch oder eigene Implementierung; Lizenz/Java-Port prüfen) | Golden-Diffs auf 10 Paaren; große Datei (50 MB) ohne Speicherüberlauf |
| P5 Notizen | Ordner, Tags, Vorlagen, Anhänge, Sperre (BiometricPrompt + Keystore) | Sperre: nach Biometrie-Änderung Schlüssel ungültig, Warnung sichtbar; Export/Import Roundtrip |
| P6 Stift | Stift-Notizen über Jetpack Ink, Radierer, Speicherung als Strich-Daten | Stift-Simulation auf Android 14+ (Debug-Property); Strich-Round-Trip; Latenzmessung vor/nach input-motionprediction |
| P7 Sprache | Sprachnotiz mit whisper.cpp tiny/base oder Moonshine (MIT-Modell) | Transkript-Fehlerrate auf 20 deutschen Testaufnahmen; Zeit pro Minute Aufnahme |
| P8 Handschrift | ML Kit Digital Ink nach Lizenzentscheidung; Suche im erkannten Text | Erkennungsrate auf 50 Testwörtern; Suche findet Wort in handgeschriebener Notiz |
| P9 KI | Schreiben, Umschreiben, Erklären, JSON-Reparatur (Grammatik-Zwang), Tags; RAG-Suche über Notizen | Messung Tokens/s, Peak-RAM; JSON-Reparatur: 30 kaputte Dateien, Anteil gültiger Ergebnisse; Tags-Qualität an 30 Notizen |

---

## 6. Tests

- **Parser und Formatter**: Golden-Dateien für JSON, YAML, XML; Fehlerposition prüfen.
- **Editor-Performance**: Frame-Zeiten beim Scrollen in 50-MB-Dateien (Macrobenchmark, Pixel + Tab).
- **Markdown**: CommonMark-Testfälle (Tabellen, Fußnoten, Task-Listen); Fußnoten im Renderer prüfen (nicht belegt).
- **Sperre**: Instrumentierter Test mit Biometrie-Simulation; Schlüssel-Invalidierung provozieren.
- **Stift**: Simulation per ADB-Property (Android 14/15); Screenshots auf Pixel und Tab.
- **Sprache**: Testaufnahmen (deutsch, englisch, Rauschen); WER messen.
- **KI**: Messprotokoll je Gerät; Qualitätsprüfung an festen Prompts (vorher definiert).
- **Lizenz-Gate**: CI-Schritt, der bei unbekannter Lizenz einer neuen Abhängigkeit abbricht (Ordo-Regel: GPL-3.0-Verträglichkeit).

---

## 7. Offene Punkte

- Lizenz SQLCipher, Sora-API (403), EmbeddingGemma-Dateigröße, multilingual-e5/bge-m3 nicht geklärt.
- Stift-Handschrift (FOSS-Modell) nicht belegt; ML-Kit-Lizenzfrage offen.
- Tokens/s auf Telefon für Qwen3.5-4B nicht belegt.
- Acode-Funktionsliste, Markor-Verschlüsselung (AES256, nur Text) bei Ordo prüfen: Anhänge sind nicht verschlüsselt.
- Konkurrenz für JSON-/YAML-Strukturbetrachter (Android) nicht recherchiert.
