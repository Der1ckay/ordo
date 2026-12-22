# Ordo 1.2 – PDF: Recherche (Stand 11.12.2026)

Ziel laut VISION.md (Version 1.2.0, Projekt „PDF“): lesen, suchen, markieren, Notizen, Formulare ausfüllen und unterschreiben, zusammenfügen, teilen, komprimieren, Passwort; KI-Zusammenfassung. Die Recherche erweitert das um Riesen-Dateien, Reflow, Nachtmodus, Tabellen-Extraktion und lokale RAG-Fragen.

Quelle Vision: `docs/VISION.md` (nicht in `nightly-src/docs`, wie im Auftrag vermutet).
Vorarbeit: `docs/MEDIEN-RECHERCHE.md`, Anhang B, Abschnitt 2 („PDF“). Dort getroffene Entscheidungen (Belkis, 16.11.2026): kein MuPDF; PDF-Bearbeitung über `androidx.pdf`.

**Kennzeichnung der Belege:** „geprüft“ = Quelle selbst abgerufen, Wert gelesen. „übernommen“ = aus MEDIEN-RECHERCHE.md, dort mit Quelle belegt, hier nicht erneut abgerufen. „nicht belegt“ = keine Primärquelle gefunden; vor Einsatz messen.

---

## 0. Ist-Stand im Repo (read-only gelesen)

- `app/src/main/java/me/zhanghai/android/files/viewer/pdf/PdfViewerActivity.kt` (273 Zeilen): Ansicht mit `android.graphics.pdf.PdfRenderer` und `PhotoView`, Seiten-Adapter, Tresor-Prüfung (`isVaultDocument`). Also Grundlage ohne Suche, Notizen, Formulare, Textauswahl.
- `llm/`-Modul mit vendortem llama.cpp; im Code taucht `Qwen3.5-4B-Q4_0.gguf` auf (Repo-Suche über `app/src/main` und `llm/src/main/java`).
- minSdk 24, compileSdk 37 (`app/build.gradle`, Zeile 29–34).

---

## 1. Marktführer: Funktionsinventar

### 1.1 Adobe Acrobat (Android)
- **Kostenlos laut Store-Angaben:** Fill & Sign; OCR wird in einer Quelle als kostenlos, in einer anderen als Premium beschrieben, daher widersprüchlich. Quellen: https://apps.apple.com/au/app/adobe-reader/id469337564 (Search-Ausschnitt, nicht direkt geprüft) · https://play.google.com/store/apps/eventdetails/4828833334950447403 (Search-Ausschnitt).
- **Premium:** Bearbeiten von Text und Bildern, Komprimieren, Passwortschutz (laut Apple-Listing). Quelle wie oben.
- **AI Assistant:** Fragen zum Dokument mit zitierten Antworten; Play-Listing: „paid feature, free for a limited time“. Quelle: dieselben Store-Seiten.
- **Liquid Mode (Reflow):** passt das PDF für Lesen am Telefon um; Grenze: keine Dateien über 200 Seiten. https://helpx.adobe.com/acrobat/mobile/view-manage-files/liquid-mode.html (Search-Ausschnitt, nicht direkt geprüft)
- **Barrierefreiheit:** Liquid Mode mit Screenreader; für bereits barrierefreie Dokumente kann das Original-Layout besser sein. https://blog.adobe.com/en/publish/2020/12/10/adobe-delivers-enhanced-pdf-reading-experience-for-accessibility

### 1.2 Xodo PDF Reader & Editor
- Werkzeuge laut Webseite: Annotieren, Formulare ausfüllen, „Flatten“, OCR-Konverter, Schwärzen (Redact), Komprimieren, Zusammenführen, Teilen, Drehen, Neuordnen, Zuschneiden, PDF-Text bearbeiten, Signieren mit Audit-Trail, Vergleichen, PDF/A-Prüfung, Konvertierung nach/von Word, Excel, PowerPoint, HTML, Text, Bild. Plus „ASK PDF“ (ohne Erklärung). https://www.xodo.com/ (geprüft)
- Kostenmodell: „Daily free use reached. Start a Free Trial“ – tägliches Kontingent, danach Abo. https://www.xodo.com/ (geprüft)
- Herkunft: „by Apryse“, gebaut auf Apryse-SDK. https://www.xodo.com/ (geprüft)

### 1.3 PDF Expert (Readdle) – nur iOS-Listings gefunden
- Annotieren (Markierung, Stift, Formen, Notizen, Audio-Notizen), Ausfüllen (Text, Checkbox, Radio), gespeicherte Unterschrift, KI: „Summarize“, „Ask Anything“ (mit Verweisen), „Explain“. Teils Premium. https://apps.apple.com/app/id743974925 (Search-Ausschnitt)
- Android-Version: **nicht belegt** (keine Android-Feature-Liste gefunden). Preisangabe 49,99 $ aus einem einzelnen Listing.

### 1.4 Samsung Notes (Vergleich für Lese-Teil: Import, Export)
- PDF-Import und Zeichnen/Annotieren, Text im PDF bleibt nicht editierbar; Export als PDF, Word, PowerPoint, Bild, Text. https://www.samsung.com/us/support/answer/ANS10001384/ (geprüft)

### 1.5 Ordo-Ziel-Funktionen je nach VISION
Lesen, suchen, markieren, Notizen, Formulare, Signatur, zusammenführen, teilen, komprimieren, Passwort, KI-Zusammenfassung (VISION.md, Zeile 22).

---

## 2. Killer-Features (Vorschlag, mit Begründung)

1. **Vollständig offline mit Tresor.** Ordo hat bereits Tresor-Logik in der PDF-Ansicht. Keiner der drei Marktführer kombiniert lokale KI mit Tresor-Dokumenten ohne Cloud. Begründung: VISION.md „Was auf dem Gerät geht, bleibt auf dem Gerät“. (Repo-Stand + VISION.md)
2. **Lokale Fragen an das PDF (RAG) mit Seitenangabe.** Acrobat zitiert, braucht aber Cloud-/Abo-Dienst (Store-Angaben oben). Ordo-Variante: Chunks + Embeddings + Suche auf dem Gerät, Antwort mit Seitenverweis.
3. **Echtes Schwärzen.** Xodo hat „Redact“ (1.2). Ordo-Anspruch: Text und Bild unter dem Rechteck entfernen und das Ergebnis neu speichern; beim Speichern prüfen, ob der Text noch extrahierbar ist. Technik-Basis: PDFium/PdfBox, Umsetzung nicht belegt.
4. **Riesige Dateien ohne Absturz.** `androidx.pdf` nennt in alpha01–alpha03 als bekanntes Problem „performance issues on very large PDF documents (> 250 MB)“ (https://developer.android.com/jetpack/androidx/releases/pdf, Abschnitt alpha01/alpha02/alpha03). Der Stand dieses Punkts in beta01 ist nicht ausgewiesen → selbst messen.
5. **Tabellen in CSV/XLSX.** Acrobat/Xodo nennen Konvertierung zu Excel (1.2), aber keine Tabellen-KI auf dem Gerät belegt. Ordo-Chance: Table Transformer (MIT, s. 3.3) als Erkennung, lokaler Export.
6. **Reflow mit Nachtmodus.** Liquid Mode existiert bei Adobe (1.1). Ordo könnte Text über den PDF-Textlayer (PDFium/androidx.pdf) neu setzen. Bei gescannten PDFs nur mit OCR.

---

## 3. Open-Source-Bausteine

Alle Lizenzen am Quell-Repo geprüft, sofern nicht anders markiert.

### 3.1 Rendering und Viewer

| Baustein | Lizenz | GPL-3.0-kompatibel | Größe | Stand | Quelle |
|---|---|---|---|---|---|
| PDFium (Google, Chromium-PDF) | BSD-3-Klausel **und** Apache-2.0 (Doppellizenz) | ja | – | – | https://pdfium.googlesource.com/pdfium/+/refs/heads/main/LICENSE (geprüft) |
| PdfiumAndroidKt 2.0.3 (Binding, Bitmap-Rendering, ab API 21) | Apache-2.0 (LICENSE-Datei geprüft; GitHub-API meldet NOASSERTION) | ja | arm64 5,2 MB unkomprimiert / 2,6 MB komprimiert (übernommen) | 26.07.2026 (übernommen) | https://api.github.com/repos/johngray1965/PdfiumAndroidKt (geprüft) · https://raw.githubusercontent.com/johngray1965/PdfiumAndroidKt/main/LICENSE (geprüft) |
| androidx.pdf 1.0.0-beta01 (`pdf-viewer-fragment`) | Apache-2.0 (übernommen) | ja | – | 26.08.2026 | https://developer.android.com/jetpack/androidx/releases/pdf (geprüft) |
| MuPDF 1.28.5 (`fitz`) | **AGPL-3.0** (geprüft) | mit Einschränkung: Netzwerk-Klausel | 10,8 / 5,5 MB je ABI (übernommen) | 25.09.2026 | https://api.github.com/repos/ArtifexSoftware/mupdf (geprüft) · Entscheidung Belkis: kein MuPDF (MEDIEN-RECHERCHE.md, Entscheidung 3) |
| PdfBox-Android (Port Apache PDFBox) | Apache-2.0 (geprüft) | ja | nicht gemessen | **letzter Push 18.03.2024**, 1206 Sterne (geprüft) | https://api.github.com/repos/TomRoush/PdfBox-Android (geprüft) |
| qpdf (C++, Komprimieren, Passwort, Zusammenführen) | Apache-2.0 (geprüft) | ja | nicht gemessen | Push 05.12.2026 (geprüft) | https://api.github.com/repos/qpdf/qpdf (geprüft) |

Hinweise:
- androidx.pdf ist ab alpha18 auf `minSdk = 28` zurückportiert, mit `sdk-extension < 13` (https://developer.android.com/jetpack/androidx/releases/pdf, Abschnitt alpha18, geprüft). Ordo ist bei minSdk 24. Für API 24–27 braucht es den Fallback PdfRenderer (wie im Repo heute) oder PDFium direkt.
- Der Leitfaden nennt noch API 31 + Erweiterung 13 (MEDIEN-RECHERCHE.md, Anhang B, Abschnitt 2 – Widerspruch, übernommen). Vor dem Einsatz am Gerät prüfen.
- `EditablePdfViewerFragment`, `AnnotationsView`, `OcrProvider`, `PdfViewer` sind `@ExperimentalPdfApi` (androidx.pdf beta01, geprüft).
- Die OCR-Standardimplementierung `MlKitOcrProvider` liegt in `pdf-ocr-play-services` (ML Kit) (androidx.pdf beta01, geprüft). Siehe ML-Kit-Risiko in 3.4.

### 3.2 Werkzeuge: zusammenführen, teilen, komprimieren, Passwort

- **qpdf** (Apache-2.0): inhaltserhaltend, Passwort, Linearisierung. Android-Build (NDK) nicht geprüft; eigene Native-Pipeline nötig (wie bei LibreOfficeKit, MEDIEN-RECHERCHE Anhang B, übernommen).
- **PdfBox-Android** (Apache-2.0): Stand März 2024 (geprüft). Für Zusammenführen/Teilen/Umordnen ausreichend, wenn Tests grün sind. Risiko: der Port wird nicht mehr gepflegt (Push 2024).
- Kompression über Bildneukodierung: nicht belegt (Werkzeug nicht identifiziert).

### 3.3 OCR und Tabellen

- **Tesseract** (Apache-2.0, geprüft: https://api.github.com/repos/tesseract-ocr/tesseract). Android-Brücke **Tesseract4Android** (Fork von tess-two, Apache-2.0, Push 05.02.2026, geprüft: https://api.github.com/repos/adaptech-cz/Tesseract4Android).
- **PaddleOCR / PP-OCRv6** (Apache-2.0, geprüft: https://github.com/PaddlePaddle/PaddleOCR). Modelle: tiny 1,5 M, small 7,7 M, medium 34,5 M Parameter (Angabe der Seite; Einheit bei tiny/small unklar). Offizielles Android-Beispiel nutzt ONNX Runtime 1.21.1, minSdk 26, OpenCV 4.5.3 (https://www.paddleocr.ai/latest/en/version3.x/inference_deployment/cross_platform/android_deployment.html, Search-Ausschnitt). Messung: ca. 420 ms für 5 Textzeilen auf einem alten Gerät (GM1900, Android 9); das ist eine einzelne Probe und kein Richtwert.
- **Table Transformer** (`microsoft/table-transformer-detection`, MIT, 28,8 M Parameter, Tabellenerkennung auf PubTables-1M, geprüft: https://huggingface.co/microsoft/table-transformer-detection). Für das Telefon muss er nach ONNX oder TFLite konvertiert werden; Konvertierung und Laufzeit **nicht belegt**.
- **tabula-java** (MIT, geprüft: https://api.github.com/repos/tabulapdf/tabula-java) – Java-Lösung für Tabellen mit Textlayer, Push März 2025.

### 3.4 Lizenzfallen

- **ML Kit (Google)**: Die Nutzungsbedingungen behandeln Modelle als „related software“ und verbieten das Auslesen oder Reverse-Engineering (https://developers.google.com/ml-kit/terms, geprüft). Ob das mit GPL-3.0-Weitergabe in Konflikt steht, ist eine Juristenfrage; die Seite selbst äußert sich nicht. Konsequenz: ML Kit nicht als Standard-OCR oder -Übersetzung einbauen, bevor die Frage geklärt ist.
- **ML Kit Text-OCR per androidx.pdf**: derselbe Vorbehalt; Ersatz Tesseract oder PaddleOCR.

### 3.5 Rendering-Alternativen für Tests

- PDFium ist die Engine hinter vielen Apps; die Doppellizenz ist unproblematisch (3.1).
- Der Stand der Formular- und Annotations-Unterstützung von PdfiumAndroidKt ist laut MEDIEN-RECHERCHE „nicht belegt“. Vor Einsatz messen.

---

## 4. KI-Einsätze und Modelle

### 4.1 Modell

- **Qwen3.5-4B**: Lizenz **Apache-2.0** (Metadaten des Repos geprüft: https://huggingface.co/Qwen/Qwen3.5-4B). Kontext nativ 262.144 Token. Thinking ist standardmäßig an, abschalten mit `enable_thinking` = false (Modellkarte geprüft).
- Größen GGUF (Community-Build unsloth, geprüft: https://huggingface.co/unsloth/Qwen3.5-4B-GGUF): Q4_0 2,58 GB, Q4_K_M 2,74 GB, Q8_0 4,48 GB, BF16 8,42 GB. Ordo nutzt bereits Q4_0.
- **Geschwindigkeit auf dem Telefon: nicht belegt.** Die einzige Studie mit Qwen3-4B auf Snapdragon 8 Gen 3 (Q4_0, llama.cpp b7588, Android 15, 16 GB RAM) gibt Latenzen je Operator, aber keine Tokens/s im Text (https://arxiv.org/html/2605.27435, geprüft; Autoren: Pu Li, Jiawen Qi, Qinyu Chen, 22.05.2026). Ein Forumsbeitrag nennt 15–30 Tokens/s für Qwen 3 4B Q4_K_M auf einem Snapdragon 8 Gen 2 (https://dev.to/engineeredai/run-a-local-llm-on-android-what-ram-tier-you-need-and-which-models-actually-work-2nkp, Search-Ausschnitt, nicht gemessen, keine Kontrollbedingungen).
- **Messauftrag:** `llama-bench` auf Pixel und Tab mit Q4_0 und Q4_K_M, Prompt 512 und 2048 Token, 4 Threads und 6 Threads, je 3 Läufe; Ergebnis in dieser Datei nachtragen.
- **RAM:** Das Modell allein belegt rund 2,6 GB; dazu KV-Cache. llama.cpp empfiehlt für den Android-Build einen Kontext um 4096, größere Werte können den Speicher sprengen (https://github.com/ggml-org/llama.cpp/blob/master/docs/android.md, geprüft). Auf 4-GB-Geräten ist das eng; Schwelle messen.
- **Lizenz llama.cpp:** MIT (geprüft: https://api.github.com/repos/ggml-org/llama.cpp).

### 4.2 Einsätze

| Funktion | Ansatz | Modell / Werkzeug | Erwartung | Beleg |
|---|---|---|---|---|
| Zusammenfassung | Seiten in Blöcke (Map-Reduce), Thinking aus | Qwen3.5-4B Q4_0 | langsam, aber lokal; Länge messen | Modellkarte geprüft |
| Lokale RAG-Fragen | Chunk → Embedding → Suche → Antwort mit Seite | Embedding (s. u.), SQLite FTS5 + Vektorsuche | Antwortzeit messen | Pocket RAG (arXiv 2602.13229): 14,2 s → 3,7 s, aber Gerät und Modellgröße nicht genannt (geprüft) |
| Übersetzung | On-device-Modell je Sprachpaar | Opus-MT (Apache-2.0 laut HF-Metadaten, geprüft: https://huggingface.co/Helsinki-NLP/opus-mt-de-en); Größe nicht angegeben | nicht gemessen | Lizenz am Repo-Metadatum geprüft |
| Tabellen | Erkennung Table Transformer → Zellen über Textlayer → CSV | MIT-Modell, 28,8 M | nicht belegt | s. 3.3 |
| Bild-Text (gescannt) | OCR vor dem RAG | Tesseract4Android oder PaddleOCR PP-OCRv6 | ms pro Seite messen | s. 3.3 |

### 4.3 Einbettungsmodelle (für RAG)

- **EmbeddingGemma-300M**: 300 M Parameter, 768 Dimensionen (Matryoshka auf 512/256/128), Kontext 2048, über 100 Sprachen, QAT-Varianten Q4_0/Q8_0 (https://huggingface.co/google/embeddinggemma-300m, geprüft). **Lizenz: Gemma Terms of Use, nicht Apache** → GPL-3.0-Verträglichkeit und Weitergabe prüfen. Dateigröße **nicht belegt**.
- Alternative mit klarer Lizenz (multilingual-e5-small, MIT, bge-m3, MIT): nicht verifiziert, da die Modellseite nicht abrufbar war. Vor Einsatz prüfen.
- **sqlite-vec** (Apache-2.0, Push 18.05.2026, geprüft: https://api.github.com/repos/asg017/sqlite-vec); die Beschreibung nennt keine Android-Bindung → selbst bauen oder Bindung prüfen.
- **SQLite FTS5**: SQLite ist gemeinfrei („dedicated to the public domain“, https://www.sqlite.org/copyright.html, geprüft). FTS5 ist in SQLite enthalten; die Copyright-Seite nennt FTS5 nicht gesondert (Android-Builds haben es je nach Variante).

### 4.4 Kompakte Alternativen (Forschung)

- SlimLM (arXiv 2411.09944, geprüft): Dokumentassistenz auf Galaxy S24 mit 125 M bis 7 B Parametern. Modellklassen für sehr kleine Geräte.
- Pocket RAG (arXiv 2602.13229, geprüft): On-device-RAG auf Android, Genauigkeit 94,5 % (physisch) und 97,0 % (psychisch), Antwortzeit 14,2 s → 3,7 s. Die Zusammenfassung enthält **keine** PDF-Angabe; die Behauptung „PDF-Handbücher“ aus einem Suchausschnitt ist nicht bestätigt.
- Mobile-LLM-Leistungsstudie (arXiv 2410.03613, geprüft nur Titel und Abstract): Gerätezahlen nicht im Abstract. Zahlen zur Decodierung nicht verwendet.

---

## 5. Risiken

1. **Beta- und experimentelle APIs** (androidx.pdf beta01; Bearbeitung `@ExperimentalPdfApi`). Vertrag kann sich ändern (geprüft).
2. **minSdk-Lücke**: Ordo 24, androidx.pdf ab 28 (geprüft). Zwei Viewer-Pfade = doppelte Tests.
3. **Riesige PDFs**: bekannte Probleme über 250 MB in alpha-Versionen (geprüft). Aktueller Stand ungeklärt.
4. **Lizenz**: ML Kit (3.4), Gemma-Terms bei EmbeddingGemma (4.3), AGPL bei MuPDF (ausgeschlossen durch Entscheidung).
5. **Passwort- und Tresor-PDFs**: Entschlüsselung im Speicher; Vorschau-Cache darf keine Klartext-Seiten auf die Platte schreiben. Nicht belegt, im Test prüfen.
6. **Signatur**: visuelle Unterschrift ≠ kryptografische Signatur. Ordo muss klar angeben, was passiert. PdfBox-Android (2024) für kryptografische Signaturen nicht geprüft.
7. **Schwärzen**: Entfernen von Text unter dem Rechteck ist fehleranfällig; ohne Prüfung kein Versprechen.
8. **Rechenzeit der KI**: Qwen3.5-4B auf dem Telefon ohne belegte Zahl; Zusammenfassung eines 300-Seiten-PDF kann Minuten dauern (Schätzung, nicht gemessen).
9. **Speicher**: PdfRenderer und PDFium brauchen Bitmap-Caches; OutOfMemory bei großen Seiten nicht gemessen.
10. **Lücken in der Quellenlage**: PDF-Formulare mit XFA, Digitale Signaturen, Barrierefreiheit (PDF/UA) sind nicht geprüft.

---

## 6. Phasenplan mit prüfbaren Zielen

| Phase | Inhalt | Prüfung (Test) |
|---|---|---|
| P0 Messen | Korpus: 10 PDFs (1 MB, 50 MB, 250 MB, 600 MB, gescannt, Passwort, Formular, Tresor). Baseline mit heutigem PdfRenderer | Messprotokoll mit Öffnungszeit, Peak-RAM je Datei; Entscheidung dokumentiert |
| P1 Lesen | androidx.pdf-Viewer für API 28+, PdfRenderer-Fallback unter 28. Suche, Gliederung (Outline), Lesezeichen, Nachtmodus (eigener Farbfilter; nicht belegt als Fremdbaustein) | Instrumentierter Test: Suche findet Treffer auf Seite 1 und 500 im 500-Seiten-PDF; Nachtmodus-Screenshot auf Pixel und Tab |
| P2 Markieren | Highlights, Notizen über `EditablePdfViewerFragment`; Stift über Jetpack Ink (1.0.0 stabil seit 17.12.2025, 1.1.0-alpha13 vom 02.12.2026, geprüft: https://developer.android.com/jetpack/androidx/releases/ink) | Speichern, neu öffnen, Annotation erhalten (Round-Trip-Test mit PdfBox als Gegenprobe) |
| P3 Formulare und Unterschrift | Feldausfüllung, gespeicherte Unterschrift als Bild; Hinweis „visuell“ | Testformular mit 5 Feldtypen (Text, Checkbox, Radio, Dropdown, Datum) → Speichern → Lesen in Acrobat/PDFium |
| P4 Werkzeuge | Zusammenführen, Teilen, Umordnen (PdfBox-Android), Komprimieren, Passwort (qpdf per NDK) | Golden-Dateien: Seitenzahl, Textextraktion, Dateigröße vor/nach; Passwort-Roundtrip |
| P5 OCR | Tesseract4Android, Sprache Deutsch und Englisch; gescannte Seite | Genauigkeit auf 20 gescannten Seiten (Zeichenfehlerrate, festgelegt), Zeit pro Seite |
| P6 KI | Zusammenfassung (Qwen3.5-4B, Thinking aus), RAG mit FTS5 + Embedding, Tabellen | Messprotokoll: Tokens/s, Peak-RAM, Antwortzeit; Antwort enthält Seitenangabe; Tabellen-Testset |
| P7 Schwärzen | Text und Bild unter Rechteck entfernen | Prüfung: extrahierter Text enthält die geschwärzte Zeichenfolge nicht (Testdokument mit bekannten Strings) |

Reihenfolge und Abbruchkriterium: P0 bis P4 vor KI; KI erst, wenn Lesen und Werkzeuge auf dem Korpus grün sind (VISION.md: „Jede Minor-Version ist ein eigenes großes Projekt“).

---

## 7. Tests

- **Korpus**: eigene Testdateien (Tresor-Ordner nicht im Repo). Für fremde PDFs braucht es eine Lizenzprüfung; pdf.js-Testdateien nicht verifiziert.
- **Fuzzing**: beschädigte PDFs gegen PdfBox/qpdf-Eingänge; kein Absturz, sauberer Fehler.
- **Unit**: Suche-Indexlogik, Chunking für RAG, Seitenzuordnung bei Tabellen.
- **Instrumentiert**: Öffnen, Blättern, Suche auf API 24, 28, 35 (Emulator + Pixel + Tab).
- **Speicher**: Test mit 600-MB-Datei, Peak-RAM mit `dumpsys meminfo`; Grenzwert festlegen.
- **KI**: Messprotokoll (Tokens/s, Peak-RAM) je Gerät; Antwortqualität an 30 Fragen mit Seitenverweis.
- **Barrierefreiheit**: TalkBack-Durchgang; Nachtmodus-Kontrast messen.

---

## 8. Offene Punkte

- Android-Feature-Liste von PDF Expert nicht gefunden.
- Tokens/s für Qwen3.5-4B auf Android nicht belegt.
- Größe PdfBox-Android, qpdf, Tesseract-Daten, EmbeddingGemma nicht gemessen.
- Lizenz multilingual-e5 und bge-m3 nicht verifiziert (Modellseite nicht abrufbar).
- Lizenz SQLCipher (falls Tresor-Verschlüsselung der Datenbank): GitHub meldet NOASSERTION, LICENSE-Abruf 404; nicht geprüft.
