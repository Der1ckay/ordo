# Ordo Scanner (Minor 1.4.0) – Marktrecherche und Bauplan

Stand: 11.12.2026. Auftrag: Scanner auf Niveau von Adobe Scan und Microsoft Lens, ohne harte Abhängigkeit von Google Play Services (F-Droid-tauglich). Quellen: GitHub-API und LICENSE-Dateien (abgerufen 11.12.2026), Entwicklerdoku, Hersteller-Hilfeseiten. Seiten mit HTTP 403 sind mit **(Suchtreffer)** markiert: belegt ist dann nur der Ausschnitt aus dem Suchergebnis.

Lizenzeinordnung GPL-3.0: Apache-2.0, MIT, BSD sowie LGPL sind GPL-3.0-kompatibel (GNU-Lizenzliste, https://www.gnu.org/licenses/license-list.html, in dieser Runde nicht erneut abgerufen).

Vorarbeit im Repo (nicht verändert): `r107/vision/docs/VISION.md`, Zeile 24 (Ziel 1.4.0: Kanten, Perspektive, Säubern, mehrseitige PDFs, Texterkennung, QR- und Barcodes) und `docs/MEDIEN-RECHERCHE.md` (PDF-Bausteine, Abschnitt 2).

---

## Zusammenfassung

1. Der Kern eines Scanners (Kantenerkennung, Perspektive, PDF) ist mit OpenCV, dem Plattform-PDF-Schreiber und PdfBox-Android machbar. Alles Apache-2.0 bzw. Plattform.
2. Die bequemste Lösung, der ML-Kit-Dokumentenscanner von Google, scheidet aus: Er läuft über Google Play Services, und F-Droid verbietet das ausdrücklich.
3. Die Lücke im Markt ist real: Microsoft hat Lens eingestellt, die Nachfolgerin OneDrive kann Scans nicht lokal speichern. Adobe Scan begrenzt die kostenlose Texterkennung auf 25 Seiten. Ein kostenloser, kontofreier, lokaler Scanner mit Volltext-PDF ist also die Chance.
4. OCR: PP-OCRv5 (Apache-2.0, 5 Mio. Parameter) ist der aussichtsreichste Kandidat. Tesseract (Apache-2.0) ist der sichere Fallback, mit deutlich älterer Technik. Beide sind auf dem Telefon nicht gemessen.
5. QR und Barcodes: ZXing oder zxing-cpp (beide Apache-2.0), ohne Play Services.
6. Die Zeiten für Kanten und Entzerren auf dem Telefon habe ich nicht gefunden. Dieser Teil muss gemessen werden.

---

## a) Marktführer: Funktionsinventar

| Funktion | Adobe Scan | Microsoft Lens (eingestellt) | ML-Kit-Dokumentenscanner (Google, Play Services) |
|---|---|---|---|
| Kantenerkennung, Auto-Aufnahme | Live-Erkennung mit blauen Punkten an den Ecken; „Looking for document“; manuelle Aufnahme, wenn nichts gefunden wird (Suchtreffer: https://apps.apple.com/app/adobe-scan-digital-pdf-scanner/id1199564834, https://www.adobe.com/devnet-docs/adobescan/ios/en/scan.html) | nicht mehr verfügbar | Dokumente aus Bildern digitalisieren; Modelle und UI kommen über Play Services (https://developers.google.com/ml-kit/vision/doc-scanner/android) |
| Krümmung von Buchseiten | Krümmungskorrektur, wenn nicht alle vier Ränder sichtbar sind (Suchtreffer: Adobe-Doku, s. o.) | – | nicht belegt |
| Perspektive | Ja (Suchtreffer) | nicht geprüft | nicht geprüft |
| Säubern | Helligkeit, Kontrast, Radierer für Daumen, Flecken und Falten; KI stellt den Hintergrund wieder her (Suchtreffer: https://apps.apple.com/app/adobe-scan-paper-scanner/id1199564834) | nicht geprüft | nicht belegt |
| Mehrseitige PDF | Ja (Suchtreffer, Adobe-Doku) | Ja (Suchtreffer, Support-Seite nennt nur die Abschaltung) | nicht belegt |
| OCR zu durchsuchbarem PDF | Ja; kostenlos 25 Seiten, Kauf 100 Seiten (Suchtreffer: App-Store-Seite) | nicht mehr verfügbar | Texterkennung auf dem Gerät („Text recognition v2“) (https://developers.google.com/ml-kit/vision/document-scanner) |
| Export Word, Excel, Passwort, Komprimierung | Premium (Suchtreffer) | – | nicht belegt |
| Konto nötig | Adobe-Konto; Cloud-Abhängigkeit nicht im Detail geprüft | Microsoft-Konto (Support-Seite: Zugriff nur mit letztem Konto) | nicht belegt |
| QR und Barcodes | nicht belegt | nicht belegt | nicht belegt |

Microsoft Lens: Die Unterstützung endete laut Microsoft am 09.02.2026, Scans waren bis 09.03.2026 möglich. Die Empfehlung ist die OneDrive-App, und Scans lassen sich dort nicht lokal speichern (https://support.microsoft.com/en-us/lens/retirement-of-microsoft-lens, abgerufen 11.12.2026). Zwischenzeitlich war die Microsoft-365-Copilot-App genannt worden (Suchtreffer, z. B. https://www.windowscentral.com/software-apps/microsoft-lens-is-dead-microsoft-wants-you-on-onedrive-but-it-doesnt-let-you-save-scans-locally).

---

## b) Killer-Features gegen die Marktführer

1. **Vollständig lokal, ohne Konto und ohne Play Services.** Das ist der stärkste Gegenpol zu Adobe (Konto, Cloud, Seiten-Limit) und zu Microsofts OneDrive (kein lokales Speichern).
2. **Kostenloser Volltext-OCR ohne Seitenlimit.** Adobes 25-Seiten-Grenze (Suchtreffer) wird so zum Verkaufsargument.
3. **Lokales Speichern und Exportieren als Standard** (PDF, JPEG, PNG). Dazu passt ein offener Dateiort im Dateimanager von Ordo. (Produktidee.)
4. **Gleiche Pipeline für Foto und Dokument.** Der Scan geht in dieselbe Dateiverwaltung wie Bilder, Dokumente und Archive aus dem übrigen Ordo. (Produktidee.)
5. **Entzerren mit gemessener Zeit.** Ein Scan zeigt beim Anlegen die gemessene Verarbeitungszeit. Keine Quelle, aber so kann Ordo gegen die Konkurrenz messbar beweisen, dass es schneller arbeitet. Das gilt nur, wenn die Messung tatsächlich gemacht wird.

---

## c) Bausteine: Lizenz, Größe, Tempo

### Kante, Perspektive, Bereinigung

| Baustein | Lizenz (Quelle) | Stand / Aktivität | Hinweis |
|---|---|---|---|
| OpenCV | Apache-2.0 (https://github.com/opencv/opencv, GitHub-API) | 91.977 Sterne, Push 10.12.2026 | Konturen, Ecken, Homographie (`getPerspectiveTransform`), Adaptive Schwelle, Entrauschen. Android-SDK als Modul; Größe nicht gemessen. |
| UVDoc (Entzerren gekrümmter Seiten) | Code: Lizenz laut Repo-Metadaten bei https://github.com/tanguymagne/UVDoc **nicht geprüft**; eine Kopie auf Hugging Face nennt MIT (Suchtreffer) | kein offizielles Mobile-Export (ONNX, TFLite, CoreML) gefunden | Nur Experiment. Entscheidung nach Lizenzprüfung am Upstream-Repo. |
| docuwarp (PyPI) | Lizenz nicht geprüft | Python-Paket, kein Android | nur als Referenz, nicht ausliefern |

Kanten und Ecken mit OpenCV sind der sichere Weg. Für Kanten bei schlechtem Licht gibt es keine geprüfte Alternative.

### PDF

| Baustein | Lizenz (Quelle) | Stand | Hinweis |
|---|---|---|---|
| Plattform-`PdfDocument` | Android-Plattform, keine Abhängigkeit | – | Mehrseitiges PDF ohne Bibliothek. Dokumentation nicht erneut abgerufen. |
| PdfBox-Android | Apache-2.0 (https://github.com/TomRoush/PdfBox-Android, GitHub-API) | 1.206 Sterne, letzter Push 18.03.2024 | Unsichtbare Textschicht einfügen und PDFs komprimieren. Pflege gering. |
| PdfiumAndroid / PdfiumAndroidKt | Apache-2.0 (Repo-Recherche, MEDIEN-RECHERCHE.md, Abschnitt 2) | 2.0.3 vom 26.07.2026 | Anzeige der Ergebnisse, Vorschau. |
| iText | AGPL (Lizenz nicht erneut geprüft) | – | **Nicht verwenden**: AGPL. |

### OCR

| Baustein | Lizenz (Quelle) | Größe / Tempo | Hinweis |
|---|---|---|---|
| Tesseract | Apache-2.0 (https://github.com/tesseract-ocr/tesseract, GitHub-API, 77.862 Sterne, Push 10.12.2026) | tessdata_fast (Ganzheit, Stand Snapshot): 336 MiB komprimiert, 668 MiB unkomprimiert (https://github.com/freedomofpress/dangerzone/issues/545, älterer Snapshot). Einzelne Sprache eng: 4,11 MB (https://huggingface.co/lm-kit/tessdata-fast/blob/main/eng.traineddata). deu-Größe nicht gefunden. | Android-Wrapper: Tesseract4Android, Apache-2.0 (https://github.com/adaptech-cz/Tesseract4Android, GitHub-API, Push 05.02.2026). tessdata_fast als Apache-2.0 (Suchtreffer). |
| PaddleOCR / PP-OCRv5 | Apache-2.0 (https://github.com/PaddlePaddle/PaddleOCR, GitHub-API, 94.161 Sterne, Push 03.12.2026) | 5 Mio. Parameter insgesamt (https://arxiv.org/abs/2603.24373, Suchtreffer). Erkennungsmodell mobile 17,2 MB (https://huggingface.co/PaddlePaddle/PP-OCRv5_mobile_rec/tree/main, Suchtreffer). Erkennung der Zeichen auf Server-CPU: über 370 Zeichen/s (Baidu-Blog, Suchtreffer, Xeon, nicht Android). | ncnn-Umsetzung als Community-Projekt: https://awesome.ecosyste.ms/projects/github.com%2Fnihui%2Fncnn-android-ppocrv5 (Suchtreffer, Repo-Größe 160 MB inkl. Anderem). Detektions- und Erkennungsmodell zusammen nicht gemessen. |
| RapidOCR | Apache-2.0 (https://github.com/RapidAI/RapidOCR, GitHub-API, Push 10.12.2026) | Lädt PP-OCR-Modelle über ONNX; Größe und Tempo nicht gefunden | Kandidat, um PaddleOCR ohne Paddle-Laufzeit zu nutzen. Nicht geprüft. |
| ML Kit Text Recognition | Google, proprietär; Play Services (https://developers.google.com/ml-kit/vision/doc-scanner/android) | – | **Ausschluss** für F-Droid. |

### QR und Barcodes

| Baustein | Lizenz (Quelle) | Stand |
|---|---|---|
| ZXing (Core) | Apache-2.0 (https://github.com/zxing/zxing, GitHub-API) | 34.387 Sterne, Push 10.12.2026 |
| zxing-cpp | Apache-2.0 (https://github.com/zxing-cpp/zxing-cpp, GitHub-API) | Push 10.12.2026 |
| ZXing Android Embedded | Apache-2.0 (https://github.com/journeyapps/zxing-android-embedded, GitHub-API) | Push 04.08.2024 |

### Dokumenten-Scan über Google (ausgeschlossen)

Der ML-Kit-Dokumentenscanner ist laut Google-Doku ein Play-Services-Modul: Modelle, Scanlogik und Oberfläche kommen über Play Services. Mindest-SDK 21, mindestens 1,7 GB RAM, rund 300 KB mehr Download, Abhängigkeit `com.google.android.gms:play-services-mlkit-document-scanner` (https://developers.google.com/ml-kit/vision/doc-scanner/android, Ausschnitt in der Suche; Release-Version nicht geprüft). Dazu verlangt F-Droid: Play Services sind als Beispiel für verbotene proprietäre Bibliotheken genannt, und Apps mit ihnen werden abgelehnt (https://f-droid.org/en/docs/Inclusion_Policy/). **Ergebnis: nicht einsetzen.**

---

## d) KI auf 4–8 GB

| Einsatz | Empfehlung | Stand der Belege |
|---|---|---|
| Kanten und Entzerren | OpenCV-Klassik, kein KI-Modell nötig | Kein Speicher- oder Tempo-Beleg auf dem Telefon |
| Bereinigung (Flecken, Daumen) | Klassik zuerst; ein Inpainting-Modell nur für große Flecken | Inpainting-Zahlen in Abschnitt c der Bilder-Recherche (LaMa, Qualcomm-NPU 48–75 ms bei 512×512); Dokument-Fall nicht gemessen |
| Krümmung | UVDoc nur als Experiment, Lizenz erst klären | Kein Mobile-Beleg |
| OCR | PP-OCRv5 (mobile) mit ncnn oder RapidOCR, Tesseract als Fallback | Keine Zeiten auf Android gefunden |
| Sprachen | Für Deutsch und Englisch zunächst ein Paket je Sprache, Modelle nur bei Bedarf laden | Größen pro Sprache nur für eng belegt |
| Metadaten für Suche | Erkannter Text wird im Index gespeichert, damit die Suche in Ordo ihn findet | Eigene Entscheidung, kein Quellclaim |

Ein Scan braucht mehrere Modelle nacheinander (Kanten, Bereinigung, OCR). Sie laufen nicht gleichzeitig; der Speicher wird zwischen den Schritten freigegeben. Peak-Speicher nicht gemessen.

---

## e) Risiken

1. **Play-Services-Falle:** ML Kit und Google-Scanner sind ausgeschlossen. Jede neue Abhängigkeit braucht eine Prüfung gegen die F-Droid-Regeln.
2. **OCR-Qualität:** Keine Vergleichszahl auf deutschen Belegen gefunden. Vor der Festlegung auf PP-OCRv5 oder Tesseract braucht es einen eigenen Testsatz.
3. **Lizenz der Gewichte:** Der Code ist Apache-2.0, die Modelle müssen einzeln geprüft werden (PP-OCRv5-Gewichte: nicht geprüft; UVDoc: Upstream-Lizenz offen).
4. **Pflege:** PdfBox-Android letzter Push März 2024.
5. **Tempo und Speicher:** Keine Messwerte für Kantenerkennung und OCR auf 4–8-GB-Telefonen.
6. **Kamera-Vielfalt:** Autofokus und Belichtung variieren stark zwischen Geräten. Nicht recherchiert.
7. **Rechtliches:** Dokumente sind oft sensibel. Lokaler Betrieb ist der Vorteil; Verschlüsselung der Scans im Speicher ist nicht recherchiert.
8. **Konkurrenz:** Adobe Scan und Samsung/Google haben viele Jahre Vorsprung bei Kantenerkennung. Die Chance liegt im Preis und im Datenschutz, nicht im Funktionsumfang allein.

---

## f) Phasenplan mit prüfbaren Zielen

**Phase 1 – Kamera und Kanten**
- Kamera (CameraX, Plattform), Kantenerkennung mit OpenCV, Entzerren, manuelle Ecken als Rückfall.
- Prüfung: Testsatz von 50 Fotos (Blatt, Buch, schräg, schlechtes Licht). Ziel: Ecken innerhalb von 2 % der Seitenlänge. Messung auf dem 4-GB-Gerät und dem Tab S9 Ultra; Zeit pro Seite protokollieren.

**Phase 2 – Mehrseiten-PDF ohne Abhängigkeit**
- Plattform-`PdfDocument`, Seiten sortieren, umbenennen, speichern.
- Prüfung: Ein PDF mit 100 Seiten öffnet sich in Ordo und in einem Fremdbetrachter; Seitenzahl stimmt; Dateigröße gemessen.

**Phase 3 – Bereinigung**
- Helligkeit, Kontrast, Weißabgleich, Schwarz-Weiß-Modus, Flecken-Radierer (Klassik).
- Prüfung: Referenzbilder vorher und nachher; Schwelle festlegen und im Test dokumentieren.

**Phase 4 – OCR und durchsuchbares PDF**
- PP-OCRv5 über ncnn oder RapidOCR; Tesseract als Fallback; Textschicht über PdfBox-Android oder eigene Schreibroutine.
- Prüfung: Testsatz deutscher Dokumente, Zeichengenauigkeit gemessen und festgehalten; Suche im PDF findet Wörter; Zeit pro Seite auf dem 4-GB-Gerät.

**Phase 5 – QR und Barcodes**
- ZXing oder zxing-cpp, Scan über Kamera und aus Bildern.
- Prüfung: Testsatz mit QR, EAN, Code 128, DataMatrix; Erkennungsquote pro Typ.

**Phase 6 – Krümmung (nur wenn Lizenz klar)**
- UVDoc oder Alternative, Messung gegen Phase 1.

---

## g) Testansatz

- **Unit:** Eckenberechnung und Perspektive mit synthetischen Bildern (bekannte Ecken, bekannte Ausgabe).
- **Golden-Images:** Referenzausgaben für Bereinigung und Entzerrung; Toleranz festlegen (Vorschlag ohne Quelle).
- **OCR-Genauigkeit:** Testsatz mit Soll-Text, Zeichenfehlerrate berechnen. Keine Vergleichszahl aus der Recherche verfügbar.
- **PDF-Prüfung:** Erzeugte Dateien mit einem zweiten Werkzeug öffnen (z. B. PdfBox-Validierung oder Fremdbetrachter) und Seitenzahl und Textschicht prüfen.
- **Lizenz- und Play-Services-Check:** Skript, das die Abhängigkeiten gegen eine Liste erlaubter Lizenzen und gegen `com.google.android.gms` prüft. Ein Build-Flavor ohne Play Services wird im CI gebaut. (Vorschlag.)
- **Geräte:** Low-End-Gerät mit 4 GB; Tab S9 Ultra; Ergebnisse mit Messwerten im Repo.

---

## Nicht geprüft / Lücken

- Adobe-Hilfeseiten (403): alle Adobe-Aussagen nur über Suchtreffer.
- Microsoft Lens: nur die Support-Seite, keine Aussage zur Funktionsliste der letzten Version.
- Gerätezeiten für Kanten, OCR und Entzerren: nicht gefunden, nicht gemessen.
- Lizenzen einzelner OCR-Gewichte (PP-OCRv5, RapidOCR-Modelle) und UVDoc-Upstream: nicht vollständig geprüft.
- ML-Kit-Version und Lizenzdetails: nicht erneut abgerufen.
- Verschlüsselung und Scan-Sicherheit: nicht recherchiert.
