# Recherche- & Architekturbericht: Ordo Module 1.2 (PDF-Suite) & 1.3 (Notizen & Editor)

> **Kontext:** Zielplattform ist **Ordo** ([github.com/BEKO2210/ordo](https://github.com/BEKO2210/ordo)), eine quelloffene (**GPL-3.0**), werbe- und trackingfreie Android-All-in-One-App auf Basis von **Kotlin & Android Views** mit lokalem On-Device-LLM (**`llama.cpp`** + **`Qwen3.5-4B`**) sowie Media3/FFmpeg. Alle empfohlenen Bausteine wurden an der Quelle auf **GPL-3.0- & F-Droid-Kompatibilität**, reale Versionen, Binär-/Modellgrößen und Benchmarks geprüft.

---

## (a) Marktanalyse: Was die Referenz-Apps bieten

### Übersicht & Positionierung

| App | Plattform | Lizenz / Modell | Kernstärke | Relevante Lücken / Schwächen für Ordo-Nutzer |
| :--- | :--- | :--- | :--- | :--- |
| **Adobe Acrobat Reader** | Android, iOS, Win, macOS, Web ([adobe.com](https://www.adobe.com/acrobat/mobile/acrobat-reader.html)) | Proprietär, Freemium (Abo für Edit/Convert/AI) ([adobe.com](https://www.adobe.com/acrobat/pricing.html)) | Industriestandard für AcroForm/XFA-Formulare, **Liquid Mode** (KI-Reflow für kleine Screens), **AI Assistant**, Adobe Sign ([adobe.com](https://www.adobe.com/acrobat/mobile/acrobat-reader.html)) | Teure Paywalls für Textbearbeitung, Seitenorganisation & Konvertierung; Cloud-Zwang für AI Assistant & Konvertierung ([adobe.com](https://www.adobe.com/acrobat/pricing.html)) |
| **Xodo PDF** | Android, iOS, Win, Web ([xodo.com](https://xodo.com/)) | Proprietär, Freemium/Pro; basiert auf dem kommerziellen **Apryse (PDFTron) SDK** ([xodo.com](https://xodo.com/mobile-app), [apryse.com](https://apryse.com/products/core-sdk/android)) | Sehr schnelles Rendering, Multi-Tab-Ansicht, Doppelseiten-/Präsentationsmodus, umfangreiche Annotationen/Formen, Formulare, Signaturen, Merge/Split/Komprimierung, Kollaboration (Xodo Spaces) ([xodo.com](https://xodo.com/mobile-app)) | Proprietäres SDK, Pro-Abo für OCR/Konvertierung & Cloud-Limits; tiefe Textbearbeitung im Vergleich zu Desktop eingeschränkt ([xodo.com](https://xodo.com/pricing)) |
| **PDF Expert (Readdle)** | **Nur Apple** (macOS, iOS, iPadOS, visionOS – **keine offizielle Android-App**) ([pdfexpert.com](https://pdfexpert.com/)) | Proprietär, Abo (Essential/Pro) ([pdfexpert.com](https://pdfexpert.com/pricing)) | UX-Benchmark: direktes Text-/Bild-/Link-Editing, **permanente Schwärzung (Redaction)**, Audio-Notizen auf Seiten, durchsuchbare Handschrift-Annotationen, **PDF Copilot** (Zusammenfassungen, Chat, Quiz, Keywords) ([pdfexpert.com](https://pdfexpert.com/features), [readdle.com](https://readdle.com/blog/pdf-expert)) | Existiert nicht offiziell für Android (Play-Store-Apps gleichen Namens sind Drittanbieter); Cloud-KI, geschlossenes Apple-Ökosystem ([pdfexpert.com](https://pdfexpert.com/)) |
| **Samsung Notes** | Android (Galaxy-exklusiv/optimiert), Windows ([samsung.com](https://www.samsung.com/us/support/owners/app/samsung-notes/)) | Proprietär, kostenlos (Hardware-Bindung) ([samsung.com](https://www.samsung.com/us/support/owners/app/samsung-notes/)) | Referenz für **S-Pen-Handschrift** (drucksensitiv, extrem geringe Latenz, Handballenerkennung, Auto-Straighten), **PDF-Import & -Annotation**, **Audio Bookmark** (zeitstempel-synchronisiertes Audio beim Schreiben), **Note Assist / Galaxy AI** (Formatieren, Zusammenfassen, Übersetzen, Transkription, **Math Solver**) ([samsung.com](https://www.samsung.com/us/support/answer/ANS10003344/), [samsung.com](https://www.samsung.com/global/galaxy/what-is/galaxy-ai/)) | Proprietäres Dateiformat (`.sdocx`), stark an Samsung-Hardware/Cloud gebunden; kein Markdown-/Code-Workflow ([samsung.com](https://www.samsung.com/us/support/owners/app/samsung-notes/)) |
| **Obsidian** | Android, iOS, Win, Linux, macOS ([obsidian.md](https://obsidian.md/)) | Proprietär; Kern-App kostenlos für privat & kommerziell, bezahlte Sync/Publish-Dienste ([obsidian.md](https://obsidian.md/pricing)) | Local-first Plain-Text-**Markdown** (`.md`), bidirektionale **Wikilinks `[[...]]` & Backlinks**, **Graph View**, **Properties** (YAML-Frontmatter), **Bases** (lokale Datenbank-Ansichten), **Canvas** (offenes `.canvas`-Format), riesiges Plugin-Ökosystem ([obsidian.md](https://obsidian.md/features), [obsidian.md](https://help.obsidian.md/bases)) | Kein natives Low-Latency-Stylus-Inking und kein natives PDF-Handwriting-Markup auf Android (nur über Community-Plugins wie *Notebook* oder externe Editoren) ([github.com/obsidianmd](https://github.com/obsidianmd), [obsidian.md](https://obsidian.md/plugins)) |
| **Markor** | Android ([github.com/gsantner/markor](https://github.com/gsantner/markor)) | **Apache-2.0** (Übersetzungen CC0-1.0), Open Source ([github.com/gsantner/markor](https://github.com/gsantner/markor)) | Konsequent dateisystembasiert & offline, unterstützt Markdown, `todo.txt`, Org-Mode, AsciiDoc, Plaintext; HTML-Vorschau, QuickNote/To-Do/LinkBox-Shortcuts, Syncthing/Git-freundlich ([github.com/gsantner/markor](https://github.com/gsantner/markor)) | Kein Handschrift-/Canvas-Modus, keine Backlink-/Graph-Wissensbasis, kein vollwertiger Code-/JSON-IDE-Editor ([github.com/gsantner/markor](https://github.com/gsantner/markor)) |
| **Acode** | Android ([github.com/Acode-Foundation/Acode](https://github.com/Acode-Foundation/Acode)) | **MIT** (Core Open Source; Play-Store-Pro-Version finanzierend) ([github.com/Acode-Foundation/Acode](https://github.com/Acode-Foundation/Acode)) | Mobile Code-IDE: Syntax-Highlighting für 100+ Sprachen, Multi-Tab-Editing, Command Palette, **LSP/IntelliSense** via Plugins, Git/GitHub/SSH/SFTP, integriertes **Alpine-Linux-Terminal** (via `proot` ohne Root), JS-Konsole ([github.com/Acode-Foundation/Acode](https://github.com/Acode-Foundation/Acode), [acode.app](https://acode.app/)) | WebView-basiert (schwerer als nativer Android-View-Editor), kein PDF-/Handschrift-/PKM-Fokus ([github.com/Acode-Foundation/Acode](https://github.com/Acode-Foundation/Acode)) |

---

## (b) Killer-Features für Ordo 1.2 & 1.3

Die Chance von Ordo liegt nicht im Kopieren einzelner Apps, sondern im **Schließen der Brüche zwischen diesen Welten – vollständig lokal, GPL-3.0, ohne Cloud-Zwang und nativ verzahnt mit Ordo Files, Vault, Backup, Recorder (1.5) und Bridge (1.7)**:

### Modul 1.2 — Ordo PDF Suite
1. **Ultra-schneller Multi-Tab-Viewer + echter Smartphone-Reflow („Local Liquid Mode“):**
   - Kachelbasiertes GPU/Bitmap-Rendering via PDFium mit Doppelseiten-, Präsentations-, Dark/Sepia-Invertierungs- und Split-Screen-Modus (Xodo/PDF-Expert-Niveau) ([pdfium.googlesource.com](https://pdfium.googlesource.com/pdfium/)).
   - **On-Device Smart Reflow:** Lokale Layout-/Absatz-Rekonstruktion aus PDF-Text-Koordinaten (optional unterstützt durch `Qwen3.5-4B` für mehrspaltige Paper), sodass wissenschaftliche PDFs auf Smartphones ohne Pinch-Zoom lesbar sind – komplett offline ohne Adobe-Cloud.
2. **Echte, forensisch sichere Redaction & lokales kryptografisches Signieren (PAdES / PKCS#7):**
   - Statt unsicherer schwarzer Rechtecke über erhaltenem Text entfernt Ordo beim Schwärzen tatsächlich die unterliegenden Text-/Vektor-Operatoren im PDF-Content-Stream sowie sensible XMP-/Info-Metadaten (PDF-Expert-Niveau) ([pdfbox.apache.org](https://pdfbox.apache.org/)).
   - Lokales Signieren mit eigenen `.p12`/PKCS#12-Zertifikaten aus dem **Ordo Vault** inkl. inkrementellem Speichern (`saveIncremental`) und Signatur-Verifikation ([bouncycastle.org](https://www.bouncycastle.org/licence.html)).
3. **Low-Latency-Stylus-Annotation direkt auf PDF-Seiten:**
   - Nutzt dieselbe **`androidx.ink`**-Engine wie Modul 1.3 (~4 ms Latenz), speichert Striche wahlweise standardkonform als ISO-32000-2 PDF-`/Ink`-Annotationen (in jedem Reader lesbar) oder verlustfrei als Sidecar-Ebene ([developer.android.com](https://developer.android.com/develop/ui/views/touch-and-input/stylus-input/create-ink-experience)).
4. **Vollständige Offline-Werkzeugkiste (Zero Paywall):**
   - Merge, Split, Seiten extrahieren/drehen/umsortieren, PDF-Komprimierung, AES-256-Verschlüsselung, Passwort-Entfernung, Linearisierung (Fast Web View), AcroForms ausfüllen, PDF↔Bild/Markdown-Export – lokal über `qpdf` + `PDFBox-Android` ([github.com/qpdf/qpdf](https://github.com/qpdf/qpdf)).
5. **Privater „Chat with PDF“ & Multi-PDF-RAG mit exakten Seitenzitaten:**
   - Hybride Suche (`sqlite-vec` + SQLite FTS5 + RRF) über einzelne oder hunderte PDFs im Dateimanager; `Qwen3.5-4B` antwortet **mit klickbaren Seiten- und Absatzankern** (`[S. 14, Abs. 2]`) und kann dank nativer Vision-Fähigkeit auch Diagramme, Tabellen und Scans analysieren ([huggingface.co/Qwen/Qwen3.5-4B](https://huggingface.co/Qwen/Qwen3.5-4B)).

### Modul 1.3 — Ordo Notes & Editor
1. **Einheitlicher Local-First-Workspace ohne Lock-in (Obsidian + Markor + Samsung Notes):**
   - Jede Textnotiz ist eine echte `.md`-Datei im Dateisystem (kompatibel mit Ordo Files, Backup, Syncthing, Git und Obsidian-Vaults) ([github.com/gsantner/markor](https://github.com/gsantner/markor), [obsidian.md](https://obsidian.md/features)).
   - Handschrift- & Mixed-Media-Notizen nutzen ein offenes, dokumentiertes Containerformat (Markdown + standardisiertes **JSON Canvas `.canvas`** nach [jsoncanvas.org](https://jsoncanvas.org/) + serialisierte Vektor-Ink-Layer) statt proprietärem `.sdocx`.
2. **Samsung-Notes-Klasse Handschrift auf jedem Android-Gerät (nicht nur Galaxy):**
   - ~4 ms Wet-Ink-Latenz via `androidx.ink` + `androidx.input:input-motionprediction`, Druck-/Neigungssensitivität, Handballenerkennung, Lasso-Auswahl, Geometrie-Radierer, Auto-Formen (Kreis/Pfeil/Rechteck) und **Audio Bookmarks** (live verknüpft mit Modul 1.5 Ordo Recorder / Media3: Tippen auf ein handgeschriebenes Wort springt an den exakten Audio-Zeitstempel) ([developer.android.com](https://developer.android.com/jetpack/androidx/releases/ink), [samsung.com](https://www.samsung.com/us/support/answer/ANS10003344/)).
3. **100 % Offline-Handschrift-Suche, HTR & lokaler „Math & Note Assist“:**
   - Hintergrund-Indizierung handgeschriebener Seiten über **PP-OCRv5 / TrOCR** (ohne proprietäres Google ML Kit), wodurch Handschrift wie getippter Text durchsuchbar wird ([arxiv.org/abs/2507.05595](https://arxiv.org/abs/2507.05595), [arxiv.org/abs/2109.10282](https://arxiv.org/abs/2109.10282)).
   - `Qwen3.5-4B` (Text + Vision) liefert Galaxy-AI-äquivalente Features lokal: Auto-Strukturierung chaotischer Notizen in Markdown, Zusammenfassungen, Aktionspunkte, Übersetzungen und schrittweises Lösen handgeschriebener Formeln ([huggingface.co/Qwen/Qwen3.5-4B](https://huggingface.co/Qwen/Qwen3.5-4B)).
4. **Wissensgraph & Cross-Module-Backlinks:**
   - `[[Wikilinks]]`, `#Tags`, YAML-Frontmatter-Properties, lokaler/globaler Graph View und **tiefe Querverweise auf PDF-Seiten (`[[Vertrag.pdf#page=7]]`)**, Audio-Zeitstempel und Dateien in Ordo.
5. **Nativer High-Performance Code- & JSON-Profi-Editor (Acode-Niveau ohne WebView-Overhead):**
   - Basierend auf **`sora-editor`** (nativer Android `View`) mit Tree-sitter/TextMate-Highlighting, Multi-Tab, Sticky Scroll, Code-Folding, Diff-Ansicht, Regex-Suchen/Ersetzen, konfigurierbarer Entwickler-Symbolleiste und optionalem LSP-Client ([github.com/Rosemoe/sora-editor](https://github.com/Rosemoe/sora-editor)).
   - **Dedizierter JSON-Profi-Modus:** Dual-View (Code + interaktiver kollabierbarer Tree-Viewer), Live-Validierung gegen JSON Schema (Draft 4/7/2020-12), JSONPath & `jaq`-(`jq`-kompatible) Live-Filterung, semantischer JSON-Diff, Pretty-Print/Minify sowie KI-gestütztes „Erkläre Fehler / generiere Schema / transformiere JSON“.

---

## (c) Beste Open-Source-Bausteine & On-Device-AI

### 1. PDF-Engines & Lizenz-Kompatibilität gegen Ordo (GPL-3.0)

> **Kritische Lizenzregel (FSF-Quelle):** Laut Free Software Foundation ([gnu.org/licenses/license-list.html](https://www.gnu.org/licenses/license-list.html)) ist **Apache-2.0 einseitig mit GPL-3.0 kompatibel** (Apache-2.0-Code darf in GPL-3.0-Apps eingebunden werden; [apache.org/licenses/GPL-compatibility.html](https://www.apache.org/licenses/GPL-compatibility.html)). **LGPL-2.1/3.0** und **MPL-2.0** (ohne „Incompatible With Secondary Licenses“-Hinweis, Abschnitt 3.3) sind ebenfalls GPL-3.0-kompatibel ([gnu.org/licenses/license-list.html#MPL-2.0](https://www.gnu.org/licenses/license-list.html#MPL-2.0)).
> **Achtung bei AGPL-3.0 (MuPDF, iText):** GPL-3.0 und AGPL-3.0 sind laut FSF direkt nicht frei ineinander umwandelbar; eine Kombination über Abschnitt 13 zieht die verschärften Netzwerk-Offenlegungspflichten der **AGPL-3.0** nach sich ([gnu.org/licenses/gpl-faq.html#AllCompatibility](https://www.gnu.org/licenses/gpl-faq.html#AllCompatibility)). Da Ordo ausdrücklich unter **GPL-3.0** steht und mit Modul 1.7 (**Ordo Bridge**) sogar eine Netzwerk-/MCP-Schnittstelle plant, sollten **AGPL-3.0-Engines (MuPDF, iText) konsequent vermieden werden**.

| Komponente | Aktuelle Version | Lizenz (an Quelle geprüft) | GPL-3.0-Status | Größe (`arm64-v8a`) | Rolle in Ordo 1.2 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **PDFium** via **`io.legere:pdfiumandroid`** ([github.com/johngray1965/PdfiumAndroidKt](https://github.com/johngray1965/PdfiumAndroidKt)) | `1.0.33` / `2.0.3` stabil; `3.0.4-alpha01` ([mvnrepository.com](https://mvnrepository.com/artifact/io.legere/pdfiumandroid)) | **Apache-2.0** (Wrapper), **BSD-3-Clause** (Chromium PDFium) ([pdfium.googlesource.com](https://pdfium.googlesource.com/pdfium/+/HEAD/LICENSE)) | **Kompatibel** (Empfohlen) | `libpdfium.so` ca. **2,5–4,5 MB** (alle ABIs ~10–15 MB) | **Primäre Rendering-Engine.** Moderner Kotlin-Nachfolger des archivierten `barteksc/PdfiumAndroid` (das wegen 4-KB-Alignment auf Android-15+-Geräten mit **16-KB-Page-Size** abstürzt; [developer.android.com](https://developer.android.com/guide/practices/page-sizes)). |
| **`TomRoush/PdfBox-Android`** (bzw. aktive Forks `io.github.abdulobaid`) ([github.com/TomRoush/PdfBox-Android](https://github.com/TomRoush/PdfBox-Android)) | `2.0.27.0` / `2.0.27.15` ([mvnrepository.com](https://mvnrepository.com/artifact/io.github.abdulobaid/pdfbox-android)) | **Apache-2.0** ([github.com/TomRoush/PdfBox-Android](https://github.com/TomRoush/PdfBox-Android/blob/master/LICENSE)) | **Kompatibel** (Empfohlen) | ~3–5 MB DEX/Ressourcen | **Manipulation & Schreiben:** Text-/Koordinaten-Extraktion (für Reflow & RAG), AcroForms, PDF-Annotationen (`/Ink`, `/Highlight`, `/Text`), Content-Stream-Redaction, Signatur-Container (`saveIncremental`). |
| **`qpdf/qpdf`** ([github.com/qpdf/qpdf](https://github.com/qpdf/qpdf)) | `12.4.3` ([github.com/qpdf/qpdf/releases](https://github.com/qpdf/qpdf/releases)) | **Apache-2.0** ([github.com/qpdf/qpdf](https://github.com/qpdf/qpdf/blob/main/LICENSE.txt)) | **Kompatibel** (Empfohlen) | ~1,5–2,5 MB `.so` (C++ via NDK) | **Struktur-Engine:** Verlustfreies, blitzschnelles Merge, Split, Seiten-Reorder, Linearisierung, Objekt-Reparatur, AES-256-Verschlüsselung & Passwort-Entfernung. |
| **Bouncy Castle** (`bcprov`/`bcpkix`) ([bouncycastle.org](https://www.bouncycastle.org/)) | `1.78+` / `1.80+` | **MIT** ([bouncycastle.org/licence.html](https://www.bouncycastle.org/licence.html)) | **Kompatibel** (Empfohlen) | ~3–4 MB (mit R8 stark reduzierbar) | **Kryptografie für PDF-Signaturen:** CMS/PKCS#7- & PAdES-Signierung über `PDFBox` `SignatureInterface` ([pdfbox.apache.org](https://pdfbox.apache.org/)). |
| **`androidx.pdf`** ([developer.android.com](https://developer.android.com/jetpack/androidx/releases/pdf)) | `1.0.0-alpha07`+ | **Apache-2.0** ([github.com/androidx/androidx](https://github.com/androidx/androidx/blob/androidx-main/LICENSE.txt)) | **Kompatibel** (Eingeschränkt nutzbar) | Sehr klein (nutzt System-`PdfRenderer`) | Bietet `PdfViewerFragment` für Views, erfordert aber **Android 12 (API 31) + SDK Extension 13** und bietet keine Pro-Edit-API ([developer.android.com](https://developer.android.com/jetpack/androidx/releases/pdf)). Nur als leichtgewichtige Referenz/Fallback sinnvoll. |
| **`LibrePDF/OpenPDF`** ([github.com/LibrePDF/OpenPDF](https://github.com/LibrePDF/OpenPDF)) | `4.0.0` ([github.com/LibrePDF/OpenPDF/releases](https://github.com/LibrePDF/OpenPDF/releases)) | **Dual MPL-2.0 / LGPL-2.1** ([github.com/LibrePDF/OpenPDF](https://github.com/LibrePDF/OpenPDF/blob/master/LICENSE.md)) | **Kompatibel** | ~2 MB | Alternative für PDF-Neuerzeugung (z. B. Markdown/Notizen → PDF). |
| **veraPDF** ([github.com/veraPDF/veraPDF-library](https://github.com/veraPDF/veraPDF-library)) | `1.26+` / `1.28+` | **Dual GPL-3.0+ / MPL-2.0** ([verapdf.org](https://verapdf.org/software/)) | **Kompatibel** | JVM/CLI (CI-Tool) | **CI-Qualitätssicherung:** ISO-32000-2- & PDF/A-1 bis PDF/A-4-Validierung exportierter PDFs. |
| **Poppler** ([gitlab.freedesktop.org/poppler/poppler](https://gitlab.freedesktop.org/poppler/poppler)) | `25.x` / `26.x` | **GPL-2.0 / GPL-3.0** | Kompatibel, aber nicht empfohlen | Groß (inkl. Fontconfig/Cairo/Freetype) | Aufwendiger NDK-Cross-Compile gegenüber PDFium; keine Vorteile bei Mobile-Rendering. |
| **MuPDF** ([github.com/ArtifexSoftware/mupdf](https://github.com/ArtifexSoftware/mupdf)) & **iText** ([github.com/itext/itext-java](https://github.com/itext/itext-java)) | MuPDF `1.25+` / iText `9.x` | **AGPL-3.0** | **Meiden** (AGPL-Pflichten vs. GPL-3.0) | MuPDF ~8–15 MB | Nicht einbinden, um reine GPL-3.0-Lizenzierung & Ordo Bridge sauber zu halten ([gnu.org/licenses/gpl-faq.html](https://www.gnu.org/licenses/gpl-faq.html#AllCompatibility)). |

---

### 2. Ink / Handschrift & Stylus (Android Views)

| Baustein | Version | Lizenz | Technische Eckdaten & Benchmarks |
| :--- | :--- | :--- | :--- |
| **`androidx.ink`** (`ink-authoring`, `ink-brush`, `ink-geometry`, `ink-rendering`, `ink-strokes`, `ink-storage`) ([developer.android.com](https://developer.android.com/jetpack/androidx/releases/ink)) | **`1.0.0` stabil** (`1.1.0-alpha13` für dynamische Custom Brushes) | **Apache-2.0** | Offizielle Jetpack-Ink-Engine (`minSdk 26`). Zweiphasige Pipeline: **Wet Ink** (`InProgressStrokes` / Front-Buffer) + **Dry Ink** (`CanvasStrokeRenderer`/`ViewStrokeRenderer`). Reduziert Ende-zu-Ende-Stiftlatenz auf **bis zu ~4 ms** auf unterstützter Hardware ([android-developers.googleblog.com](https://android-developers.googleblog.com/)). Enthält Geometrie-Radierer, Trefferprüfung für Lasso & Stroke-Serialisierung. |
| **`androidx.graphics:graphics-core`** ([developer.android.com](https://developer.android.com/jetpack/androidx/releases/graphics)) | **`1.0.4` stabil** (`1.1.0-beta01`) | **Apache-2.0** | Liefert `GLFrontBufferedRenderer` / `LowLatencyCanvas` unter der Haube für direkte Front-Buffer-Ausgabe ohne Multi-Buffer-Frame-Delay. |
| **`androidx.input:input-motionprediction`** ([developer.android.com](https://developer.android.com/jetpack/androidx/releases/input)) | **`1.0.1` stabil** | **Apache-2.0** | `MotionEventPredictor` extrapoliert Stylus-Bewegungen über den nächsten Display-VSync hinaus und senkt die wahrgenommene Latenz zusätzlich. |
| **JSON Canvas Spec** ([jsoncanvas.org](https://jsoncanvas.org/), [github.com/obsidianmd/jsoncanvas](https://github.com/obsidianmd/jsoncanvas)) | `1.0` | **MIT** | Offenes JSON-Format (`.canvas` mit `nodes` und `edges`) für unendliche Whiteboards – 100 % interoperabel mit Obsidian Canvas. |
| *Negativ-Empfehlung:* **Google ML Kit Digital Ink Recognition** ([developers.google.com/ml-kit](https://developers.google.com/ml-kit/vision/digital-ink-recognition)) | — | **Proprietär** (ToS verbieten Reverse Engineering) | **Nicht verwenden!** Verletzt Ordos FOSS/No-Tracking-Prinzip und führt zur Ablehnung bei F-Droid. |

---

### 3. Code-, Markdown- & JSON-Komponenten (Android Views)

| Baustein | Version | Lizenz | Größe / Besonderheiten |
| :--- | :--- | :--- | :--- |
| **`Rosemoe/sora-editor`** (`editor`, `language-textmate`, `language-treesitter`, `editor-lsp`) ([github.com/Rosemoe/sora-editor](https://github.com/Rosemoe/sora-editor)) | **`0.24.5`** (`minSdk 23`) | **LGPL-2.1+** (GPL-3.0-kompatibel) | Nativer Android `View` (kein WebView!), inkrementelles Highlighting, Sticky Scroll, Bracket-Matching, Code-Folding, Diagnostics, Inlay Hints, bidirektionales LTR/RTL-Rendering, VS-Code-TextMate-Grammatiken & LSP-Anbindung. |
| **`tree-sitter`** + **`android-tree-sitter`** ([github.com/tree-sitter/tree-sitter](https://github.com/tree-sitter/tree-sitter), [github.com/AndroidIDEOfficial/android-tree-sitter](https://github.com/AndroidIDEOfficial/android-tree-sitter)) | Core `0.24+` | **MIT** (Core & Grammatiken) / **LGPL-2.1** (Android-Binding) | Inkrementelle AST-Syntaxanalyse in C (Millisekunden-Updates bei großen Dateien); pro Sprache ca. 50–300 KB `.so` (Kotlin, Java, Python, JS/TS, JSON, Markdown, YAML, Bash, Rust, C/C++). |
| **`noties/Markwon`** ([github.com/noties/Markwon](https://github.com/noties/Markwon)) | **`4.6.2`** | **Apache-2.0** | Native `Spannable`-Rendering-Engine für Android `TextView`/`EditText` (ohne WebView), CommonMark-konform, Plugins für Tabellen, Strikethrough, Task-Lists, LaTeX, Coil/Glide-Bilder, Syntax-Highlighting und `MarkwonEditor`. |
| **`Kotlin/kotlinx.serialization`** ([github.com/Kotlin/kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization)) | **`1.8.1` – `1.10.0+`** | **Apache-2.0** | Zero-Reflection JSON-AST (`JsonElement`), Streaming-Parser, Pretty-Print/Minify für den JSON-Tree-Viewer. |
| **`networknt/json-schema-validator`** ([github.com/networknt/json-schema-validator](https://github.com/networknt/json-schema-validator)) | `1.5.x` | **Apache-2.0** | Schnelle JSON-Schema-Validierung (Draft 4, 6, 7, 2019-09, 2020-12) mit Zeilen-/Pfad-Fehlermarkierungen direkt in `sora-editor`. |
| **`jayway/JsonPath`** ([github.com/json-path/JsonPath](https://github.com/json-path/JsonPath)) | `2.9.x` | **Apache-2.0** | Standard-JSONPath-Abfragen (`$.items[?(@.price < 10)]`) in der Suchleiste. |
| **`01mf02/jaq`** ([github.com/01mf02/jaq](https://github.com/01mf02/jaq)) | `2.x` | **MIT** | Speichersicherer `jq`-Klon in Rust (über JNI/NDK als kompakte `.so` einbindbar) für mächtige JSON-Transformationen auf dem Smartphone. |

---

### 4. On-Device AI: Lokales RAG, Handschrifterkennung (HTR) & Zusammenfassung

#### A. Vorhandenes Kernmodell: `Qwen3.5-4B` via `llama.cpp`
- **Inference-Engine:** `ggml-org/llama.cpp` (**MIT**, [github.com/ggml-org/llama.cpp](https://github.com/ggml-org/llama.cpp)).
- **Modell:** `Qwen/Qwen3.5-4B` (**Apache-2.0**, [huggingface.co/Qwen/Qwen3.5-4B](https://huggingface.co/Qwen/Qwen3.5-4B)) — ~4B Parameter, hybride Architektur (Gated Delta Networks + Attention), **262.144 Tokens nativer Kontext** und **natives Early-Fusion Multimodal (Text, Bild, Video)**.
- **GGUF-Größen & RAM:**
  - `Q4_0`: **~1,5–1,9 GB**
  - `Q4_K_M` *(Empfehlung für 8–12 GB RAM)*: **~2,3–2,6 GB**
  - `Q5_K_M`: **~2,9 GB** | `Q8_0`: **~4,2–4,5 GB**
- **Geschwindigkeit auf Android (Snapdragon, speicherbandbreitenlimitiert):**
  - Snapdragon 8 Gen 3 / 8 Elite (`Q4_K_M`): **~15–25 Tokens/s** (Textgenerierung)
  - Snapdragon 8 Gen 1 (`Q4_K_M`): **~10–15 Tokens/s**
  - *Hinweis zur Multimodalität:* Der `--mmproj`-Vision-Projektor sollte **on-demand** geladen werden (z. B. für Formel-Erkennung, Tabellen-Scans oder Diagramm-Fragen) und nach Nutzung entladen werden, um den mobilen RAM-Verbrauch stabil zu halten.

#### B. Lokales RAG: Embedding-Modelle & Vektor-Datenbanken

| Embedding-Modell | Parameter | Lizenz | Quantisierte Größe (GGUF/ONNX) | Kontext | Besonderheiten / Benchmark |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **`EmbeddingGemma 2`** *(Primäre Empfehlung)* ([huggingface.co/google/embeddinggemma-2](https://huggingface.co/google/embeddinggemma-2), [blog.google](https://blog.google/)) | **270M** (Text+Code) bis **740M** (voll multimodal) | **Apache-2.0** *(Achtung: v1 stand unter restriktiven Gemma Terms of Use; v2 ist Apache-2.0!)* | **~190 MB RAM** (270M Text+Code quantisiert) | **8.192 Tokens** | Modular (lädt nur benötigte Encoder), **Matryoshka-Dimensionen (768 → 128D)** für 6× kleineren Index, läuft über `llama.cpp`/GGUF und ONNX; optional bild-/audiofähige Suche über Ordo hinweg. |
| **`Qwen3-Embedding-0.6B`** ([arxiv.org/abs/2506.05176](https://arxiv.org/abs/2506.05176), [huggingface.co/Qwen/Qwen3-Embedding-0.6B](https://huggingface.co/Qwen/Qwen3-Embedding-0.6B)) | 600M | **Apache-2.0** | **~639 MB** (`Q8_0`), ~1,2 GB (`F16`) | **32.768 Tokens** | **MTEB Multilingual ~64,33**; extrem stark für Deutsch/Englisch und lange PDF-Abschnitte direkt über `llama.cpp` ohne zweite Runtime. |
| **`bge-m3`** ([huggingface.co/BAAI/bge-m3](https://huggingface.co/BAAI/bge-m3)) | 568M | **MIT** | **~437 MB** (`Q4_K`), ~582 MB (`Q8_0`) | **8.192 Tokens** | MTEB ~63,0; unterstützt Dense + Sparse + Multi-Vector. |
| **`multilingual-e5-small`** *(Low-RAM-Profil)* ([huggingface.co/intfloat/multilingual-e5-small](https://huggingface.co/intfloat/multilingual-e5-small)) | 118M | **MIT** | **~115 MB** (`Q4_K`), ~126 MB (`Q8_0`) | 512 Tokens | Ideal für Geräte mit ≤ 6 GB RAM und mehrsprachige Notizen (DE/EN). |
| **`all-MiniLM-L6-v2`** ([huggingface.co/sentence-transformers/all-MiniLM-L6-v2](https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2)) | 22,7M | **Apache-2.0** | **~25–30 MB** (INT8 ONNX) | 256 Tokens | Extrem schnell (Millisekunden), aber nur Englisch – für deutschsprachige Nutzer zu schwach. |

**Vektor-Speicher & Hybrid-Retrieval-Architektur:**
1. **`asg017/sqlite-vec`** (`0.1.x`, **Dual MIT / Apache-2.0**, [github.com/asg017/sqlite-vec](https://github.com/asg017/sqlite-vec)) — Einzelne C-Erweiterung (**< 1 MB `.so`**, ~30 MB RAM-Baseline), direkt in derselben SQLite-DB wie Ordos Metadaten & **SQLite FTS5** (Public Domain, [sqlite.org/fts5.html](https://www.sqlite.org/fts5.html)).
   - **Latenz-Benchmarks:** **1–5 ms** bei 10.000 Vektoren; **50–70 ms** (Float32) bzw. **4–18 ms** (8-Bit-quantisiert) bei 100.000 Vektoren ([github.com/asg017/sqlite-vec](https://github.com/asg017/sqlite-vec)).
   - **Hybrid-Suche mit Reciprocal Rank Fusion (RRF, $k = 60$)** nach Cormack, Clarke & Büttcher (SIGIR 2009, [dl.acm.org/doi/10.1145/1571941.1572114](https://dl.acm.org/doi/10.1145/1571941.1572114)): Kombiniert exakte Keyword-/Code-/Zahlentreffer aus FTS5 (BM25) mit semantischen Treffern aus `sqlite-vec` in einer einzigen SQL-CTE (**5–15 ms** bei 10k Chunks, **15–80 ms** bei 100k Chunks).
2. **Skalierungs-Upgrade (> 250.000 Chunks):** **`unum-cloud/USearch`** (**Apache-2.0**, [github.com/unum-cloud/usearch](https://github.com/unum-cloud/usearch)) — HNSW-Index in C++20 mit JNI-Bindings und Binär-/Skalar-Quantisierung (wenige MB `.so`).
3. **Kontext-Design gegen „Lost in the Middle“:** Laut Liu et al. ([arxiv.org/abs/2307.03172](https://arxiv.org/abs/2307.03172)) sinkt die LLM-Abrufgenauigkeit bei Informationen in der Mitte langer Prompts signifikant. Ordo sollte daher bei PDF-Q&A Top-6 bis Top-10 RRF-Chunks (300–500 Tokens, 15 % Overlap, begrenzt auf ein mobiles KV-Cache-Budget von 4K–8K Tokens) so anordnen, dass die höchstgerankten Chunks am **Anfang und Ende** des Kontextblocks stehen, und harte Quellenangaben (`[Dokument, S. X]`) erzwingen.

#### C. 100 % Open-Source Handschrifterkennung (HTR)

| Modell / Engine | Lizenz | Größe / Parameter | Qualität & Einsatz in Ordo |
| :--- | :--- | :--- | :--- |
| **`PaddleOCR 3.0` / `PP-OCRv5`** ([github.com/PaddlePaddle/PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR), [arxiv.org/abs/2507.05595](https://arxiv.org/abs/2507.05595), [arxiv.org/abs/2603.24373](https://arxiv.org/abs/2603.24373)) | **Apache-2.0** | **5M–70M Parameter**; Kernmodelle **< 100 MB** (Mobile-Varianten wenige MB), ausführbar über **ONNX Runtime Mobile** (**MIT**, [github.com/microsoft/onnxruntime](https://github.com/microsoft/onnxruntime)) | **Primäre Hintergrund-HTR-Engine** (auch für Modul 1.4 Scanner wiederverwendbar!): zweistufig (Detektion + Erkennung), hohe Handschrift-Scores (~0,84 Englisch / ~0,80 Chinesisch), schnell und hallucinationsfrei. |
| **`TrOCR`** (`trocr-small-handwritten` / `trocr-base-handwritten`) ([arxiv.org/abs/2109.10282](https://arxiv.org/abs/2109.10282), [huggingface.co/microsoft/trocr-base-handwritten](https://huggingface.co/microsoft/trocr-base-handwritten)) | **MIT** | Small **62M**, Base **334M**, Large **558M** (~230 MB+ unquantisiert FP32; in INT8 ONNX deutlich kompakter) | Referenzqualität bei Schreibschrift: **2,89 % Character Error Rate (CER)** auf dem IAM-Handwriting-Datensatz (Aachen-Testsplit) ohne externes Sprachmodell. Ideal als optionales „High-Accuracy-Handwriting-Pack“. |
| **`Qwen3.5-4B` (Vision / `--mmproj`)** ([huggingface.co/Qwen/Qwen3.5-4B](https://huggingface.co/Qwen/Qwen3.5-4B)) | **Apache-2.0** | Bereits lokal vorhanden (+ kompakter Vision-Projektor) | On-Demand für komplexe handschriftliche **Formeln (Math-Solver)**, Skizzen/Diagramme → Mermaid-Konvertierung und gemischte Seitenlayouts. |

---

## (d) Phasenplan (Umsetzung für Ordo Kotlin Views)

### Phase 0 — Fundament, Datenmodell & Lizenz-Gate (Wochen 1–2)
- **Ziele:** Multi-Modul-Gradle-Setup (`:feature-pdf`, `:feature-notes`, `:core-editor`, `:core-ai-rag`), 16-KB-Page-Size-Check für alle nativen `.so`-Artefakte (`libpdfium.so`, `libqpdf.so`, `libsqlitevec.so`, `libllama.so`, Tree-sitter) ([developer.android.com](https://developer.android.com/guide/practices/page-sizes)).
- **Deliverables:** Einheitliches Datenformat für Notizen (`.md` + `.canvas` + `.ink.pb`), SQLite-Schema mit FTS5 + `sqlite-vec`, automatisiertes CI-Lizenz-Gate (blockiert AGPL/proprietäre Transitiv-Dependencies wie ML Kit/MuPDF/iText).

### Phase 1 — MVP: Schneller PDF-Reader + Markdown/Code/JSON-Editor (Wochen 3–7)
- **Modul 1.2 (PDF):** Multi-Tab-Viewer auf Basis von `io.legere:pdfiumandroid` (Tiled Rendering, Zoom, Outline/Lesezeichen, Textsuche, Nacht-/Invert-Modus, Passwort-PDFs), Grundwerkzeuge via `qpdf` (Merge, Split, Seiten drehen/löschen, AES-256-Schutz).
- **Modul 1.3 (Editor):** `sora-editor` (`0.24.5`) mit Tree-sitter/TextMate für 30+ Sprachen, `Markwon` (`4.6.2`) Split-/Live-Vorschau, `[[Wikilinks]]`, Backlinks, YAML-Frontmatter, Dateisystem-Vault-Browser (Markor/Obsidian-kompatibel).
- **JSON-Profi-Modus:** `kotlinx.serialization` Tree-Viewer + `networknt/json-schema-validator` Live-Diagnostics + `JsonPath`-Suche + Pretty/Minify/Diff.

### Phase 2 — Pro-PDF-Suite & Samsung-Notes-Klasse Handschrift (Wochen 8–13)
- **Stylus & Ink (`androidx.ink` + `input-motionprediction`):** Low-Latency-Canvas (~4 ms) mit Stiften/Markern/Textmarkern, Druck/Neigung, Handballenerkennung, Geometrie-Radierer, Lasso-Transform, Formen-Erkennung, unendlichem `.canvas`-Board (JSON Canvas 1.0) und PDF-Seiten-Annotationen (Export als ISO-32000-2 `/Ink` & `/Highlight` via `PdfBox-Android`).
- **Pro-PDF-Funktionen:** AcroForm-Ausfüllen, echte Content-Stream-Redaction + Metadaten-Bereinigung (`PdfBox-Android`), kryptografische PKCS#7/PAdES-Signierung (`PdfBox-Android` + Bouncy Castle + Ordo Vault), Offline-Smart-Reflow („Local Liquid Mode“).
- **Audio Bookmarks:** Direkte Kopplung an Ordos Media3/Recorder-Pipeline (Zeitstempel pro Ink-Stroke/Markdown-Absatz).

### Phase 3 — On-Device AI: Lokales RAG, HTR & Smart Assist (Wochen 14–19)
- **Lokales RAG (`sqlite-vec` + FTS5 + RRF):** Hintergrund-Indexing-Worker (`WorkManager`, lädt nur bei Idle/Laden, drosselt bei Hitze) mit `EmbeddingGemma 2` (270M Text+Code, ~190 MB RAM; optional `Qwen3-Embedding-0.6B` oder `multilingual-e5-small` je nach Geräte-RAM).
- **PDF-Q&A & Notiz-Synthese (`Qwen3.5-4B`):** Zitat-gebundene Antworten (`[Datei, S. X]`), hierarchische Zusammenfassungen, Notiz-Auto-Formatierung, JSON-Schema-Generator und Erklärung von Code-/JSON-Fehlern.
- **Offline-HTR & Vision:** `PP-OCRv5` über ONNX Runtime Mobile für durchsuchbare Handschrift im Hintergrund; optional `TrOCR` (High-Accuracy-Pack) und `Qwen3.5-4B` Vision für handgeschriebene Gleichungen (Math-Solver) und Diagramm-zu-Mermaid.

### Phase 4 — Ökosystem-Integration, Performance-Tuning & Release-Härtung (Wochen 20–24)
- **Ordo-Synergien:** Vollständige Anbindung an **Ordo Vault** (verschlüsselte Notizen/PDFs), **Ordo Backup**, **Ordo Scanner (1.4)** (direktes Einscannen als durchsuchbares PDF/Notiz), **Ordo Bridge (1.7)** (MCP-Tools wie `search_notes`, `query_pdf`, `read_json` mit Benutzerbestätigung) und **Ordo Desktop (1.8)** (Live-Editing/Tablet-Canvas).
- **Feinschliff:** `jaq`-JNI-Integration für komplexe JSON-Pipelines, Graph View (Canvas/OpenGL), Profile-Guided Optimization (Baseline Profiles) und Store-/F-Droid-Reproducible-Builds.

---

## (e) Teststrategie & Konkrete Akzeptanzkriterien

| Testebene | Konkrete Werkzeuge & Testkorpora | Messbare Akzeptanzkriterien (Definition of Done) |
| :--- | :--- | :--- |
| **1. PDF-Standard- & Korruptions-Tests** | **veraPDF** ([verapdf.org](https://verapdf.org/)), `qpdf --check`, PDF Association / ISO 32000-2 & PDFium-Corpus (verschlüsselte, rotierte, CJK/RTL-, 500-Seiten- & 200-MB-PDFs) | 0 Crashes/OOMs beim Öffnen & Scrollen von 200-MB-PDFs; exportierte/signierte PDFs bestehen `qpdf --check` und Signatur-Prüfung (Adobe/Okular/PDFBox); PDF/A-Export besteht veraPDF-Profil. |
| **2. Redaction-Forensik-Tests** | Automatisierte Tests mit `PDFTextStripper`, `qpdf --qdf` (dekomprimierte Streams) und Roh-Byte-Suche nach geschwärzten Strings | **0 Treffer** des geschwärzten Klartexts im Content-Stream, in Annotationen, XMP-Metadaten, Bookmarks und inkrementellen Vorversionen (nach Flatten/Rewrite). |
| **3. 16-KB-Page-Size- & ABI-Tests** | Android 15/16 Emulator & Geräte mit 16-KB-Page-Size; `readelf -l` / `check_elf_alignment.sh` ([developer.android.com](https://developer.android.com/guide/practices/page-sizes)) | Alle `.so`-Dateien (`pdfium`, `qpdf`, `sqlite-vec`, `llama.cpp`, `tree-sitter`, `onnxruntime`, `jaq`) sind 16-KB-aligned und starten fehlerfrei. |
| **4. Ink-Latenz-, UI- & Jank-Benchmarks** | **Jetpack Macrobenchmark** ([developer.android.com](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview)), `FrameTimingMetric`, Stylus-Synthese-Events (`MotionEvent.TOOL_TYPE_STYLUS`) | P95-Framezeit < **16,6 ms** (60 Hz) bzw. < **8,3 ms** (120 Hz) beim Scrollen großer PDFs, 50.000-Zeilen-Code-Dateien (`sora-editor`) und 10-MB-JSONs; Wet-Ink-Pipeline verifiziert aktiv (Ziel **< 10 ms** auf 120-Hz-Displays). |
| **5. Editor- & JSON-Korrektheit** | JUnit5 + Property-Based Tests (Malformed JSON, UTF-8/Surrogates, 100 Ebenen tiefe JSONs), JSON Schema Test Suite ([github.com/json-schema-org/JSON-Schema-Test-Suite](https://github.com/json-schema-org/JSON-Schema-Test-Suite)) | 100 % verlustfreies Round-Trip-Speichern (UTF-8, CRLF/LF); 0 UI-Freeze auf Main-Thread (StrictMode aktiviert); korrekte Fehlerzeilen/-spalten bei Schema-Verstößen. |
| **6. On-Device-AI & RAG-Evaluation** | Lokales Benchmark-Set (50 deutsche/englische PDFs + 200 Notizen, 150 Q&A-Paare mit Gold-Seitenzahlen); HTR-Eval auf IAM-Subset ([arxiv.org/abs/2109.10282](https://arxiv.org/abs/2109.10282)) | Hybrid-RAG (RRF): **Recall@5 ≥ 85 %**, Retrieval-Latenz **< 50 ms** bei 50k Chunks; **Citation-Faithfulness ≥ 90 %** (genannte Seite enthält faktische Antwort); HTR-CER **< 6 %** (PP-OCRv5/TrOCR); Peak-RAM-Schutz (graceful Fallback ohne LMK-Kill auf 6-GB- und 8-GB-Geräten). |
| **7. Datenschutz-, Netzwerk- & Lizenz-CI** | **F-Droid `fdroidserver` Scanner**, Gradle Dependency License Report / SBOM, Network-Sandbox-Instrumentationstest (`TrafficStats`) | **0 Bytes** ausgehender Netzwerkverkehr in Modulen 1.2 & 1.3; **0 proprietäre/AGPL-Abhängigkeiten** im APK-Manifest und Dependency-Graph; vollständige `NOTICE`/Lizenzdateien für Apache-2.0/MIT/BSD/LGPL-2.1/MPL-2.0. |
