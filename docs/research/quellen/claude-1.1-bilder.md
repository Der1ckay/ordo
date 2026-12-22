# Ordo Bilder (Minor 1.1.0) – Marktrecherche und Bauplan

Stand: 11.12.2026. Auftrag: Fotostudio auf Niveau von Lightroom Mobile, Snapseed und Samsung Galerie, mit KI, wo sie echten Vorteil bringt. Quellen: GitHub-API und LICENSE-Dateien (abgerufen 11.12.2026), offizielle Entwicklerdoku, Hersteller-Hilfeseiten. Seiten, die für den Abruf gesperrt waren (Adobe helpx: HTTP 403), sind mit **(Suchtreffer)** markiert: belegt ist dann nur der Ausschnitt aus dem Suchergebnis, nicht die ganze Seite.

Lizenzeinordnung GPL-3.0: Apache-2.0, MIT, BSD sowie LGPL-2.1 und LGPL-3.0 sind mit GPL-3.0 vereinbar (GNU-Lizenzliste, https://www.gnu.org/licenses/license-list.html – in dieser Runde nicht erneut abgerufen). CDDL-1.0 ist nicht GPL-kompatibel; LibRaw wird daher nur unter LGPL-2.1 eingebunden.

Verwendete Vorarbeit im Repo (nicht verändert): `docs/MEDIEN-RECHERCHE.md`, Anhang C (Bildbetrachter, Stand 16.11.2026), und `r107/vision/docs/VISION.md` (Zeile 21: Ziel 1.1.0 mit RAW, HEIC, AVIF, JPEG XL, 16 Bit, Kurven, Ebenen, Masken, LUTs, Stapel und KI).

---

## Zusammenfassung

1. Ordo Bilder braucht eine Galerie (Alben, Zeitleiste, Karte, Suche) und einen Viewer, bevor die Bearbeitung kommt. Der Viewer-Teil ist durch vorhandene Open-Source-Bausteine (ZoomImage, Decoder-Libs) weitgehend gelöst.
2. Die Bearbeitung ist der größte Eigenbau. Ein fertiges, GPL-kompatibles, nicht-destruktives Bearbeitungs-Backend mit Ebenen und Masken habe ich nicht gefunden.
3. Der Vorsprung gegenüber Google und Samsung liegt in Offline-Betrieb, ohne Konto, ohne Play Services und ohne Prüfung der Suchanfragen durch Menschen. Das ist auch die Positionierung von VISION.md.
4. KI-Kandidaten mit sauberer Lizenz: rembg/BiRefNet (MIT), MobileSAM (Apache-2.0), LaMa (Apache-2.0), Real-ESRGAN (BSD-3, Code), NAFNet (MIT), YuNet/SFace (MIT/Apache-2.0).
5. Lizenzfallen, die den Plan kippen können: InsightFace-Modelle (nur nicht-kommerziell), EdgeFace (CC BY-NC-SA 4.0), MobileCLIP-Modelle (nur Forschung). Für die semantische Suche fehlt damit ein geklärtes Modell.
6. Messwerte für Telefone sind dünn. Die Zahlen unten stammen fast alle von Qualcomm-NPU-Messungen, nicht von ncnn oder CPU auf 4–8-GB-Geräten. Vor jedem Baustein muss auf Zielgeräten gemessen werden.

---

## a) Marktführer: Funktionsinventar

| Funktion | Lightroom Mobile | Snapseed | Samsung Galerie | Google Fotos |
|---|---|---|---|---|
| Ebenen/Stapel | nicht belegt | Doppelbelichtung (Mischmodi) | nicht belegt | nicht belegt |
| Kurven | **nicht belegt** (in den Suchtreffern nicht genannt, vor Entscheidung auf Gerät prüfen) | nicht belegt | nicht belegt | nicht belegt |
| HSL / Farbmixer | Farbmixer mit Farbton, Sättigung, Luminanz; gezieltes Ziehen auf dem Bild (Suchtreffer: https://helpx.adobe.com/dk/lightroom-cc/using/edit-panel-android.html) | nicht belegt | nicht belegt | nicht belegt |
| Selektive Korrektur | Masken; Personen-Erkennung in Masken (laut Release-Notes der Version 12.0, Nov. 2026, zunächst iPad) (Suchtreffer: https://helpx.adobe.com/mena_ar/lightroom/mobile/whats-new/adobe-lightroom-on-mobile-release-notes.html) | Kontrollpunkte, laut einem Store-Eintrag bis zu 8 Punkte (https://apps.apple.com/fi/app/snapseed/id439438619, Suchtreffer) | Bearbeiten-Vorschläge | nicht belegt |
| Retusche | Heilen, heute „Entfernen“ genannt; KI-Erkennung von Hautfehlern (Suchtreffer: https://helpx.adobe.com/ro/lightroom-cc/using/edit-photos-mobile-ios.html) | Heilen (Personen oder Objekte entfernen) (https://apps.apple.com/fi/app/snapseed/id439438619, Suchtreffer) | Objektradierer; in Samsungs Hilfe als Labs-Funktion oder Foto-Assistent (https://www.samsung.com/au/support/mobile-devices/using-object-eraser/) | Radierer, nicht im Detail geprüft |
| Generative Füllung | Generative Entfernung (Android-Update Aug. 2025); Generative Erweiterung (Aug. 2026) (Suchtreffer: Release-Notes, s. o.) | nicht belegt | KI-Radierer, Stand Suchtreffer: Konto und Internet nötig, Wasserzeichen bei KI-Bildern (https://www.samsung.com/us/support/answer/ANS10000934) | nicht belegt |
| Perspektive | nicht belegt | Perspektive (https://apps.apple.com/fi/app/snapseed/id439438619, Suchtreffer) | nicht belegt | nicht belegt |
| Presets / LUTs | Presets, Import von DNG-Presets (Suchtreffer: Hilfe-Index und Release-Notes) | Filter | nicht belegt | nicht belegt |
| Suche | Bibliothek-Suche (nicht detailliert geprüft) | – | Galerie-Suche (nicht detailliert geprüft) | „Ask Photos“: Suche in natürlicher Sprache, experimentell; Google sagt, Abfragen können von Menschen geprüft werden (https://support.google.com/photos/answer/15318661?hl=en-en) |
| Karte | – | – | nicht belegt | Ansicht über den Suchen-Tab, Orte (https://androidcentral.com/how-use-map-browse-photos-places-google-photos, Suchtreffer; nicht offiziell) |

Nicht belegt in dieser Runde, aber für die Inventar-Liste nötig: Alben, Zeitleiste, Gesichtsgruppen, Bildunterschriften in Samsung und Google, Stapelbearbeitung und Kopieren/Einfügen von Einstellungen in Lightroom Mobile, RAW-Import in den Galerien. Vor der Festlegung auf den Geräten prüfen.

---

## b) Killer-Features gegen die Marktführer

1. **Semantische Suche komplett lokal.** Google sagt selbst, dass Ask Photos mit einer Gemini-Anfrage arbeitet und Abfragen von Menschen geprüft werden können (https://support.google.com/photos/answer/15318661?hl=en-en). Samsungs KI-Radierer braucht Konto und Internet (https://www.samsung.com/us/support/answer/ANS10000934). Ordo sucht ohne Netz, ohne Konto, ohne Prüfung. Die Bausteine dafür stehen in Abschnitt c, aber die Modellwahl ist offen (Lizenz).
2. **Karte ohne Google.** Die Karte läuft mit osmdroid (Apache-2.0, https://github.com/osmdroid/osmdroid) oder MapLibre Native (BSD-2-Clause, https://github.com/maplibre/maplibre-native) und vorgeladenen Kacheln. Google Maps als Kartenquelle schließt F-Droid aus (siehe Scanner-Bericht, Play-Services-Regel).
3. **Alle Formate, auch in der Galerie.** RAW (ARW, CR2, DNG, NEF, ORF, RAF, RW2 usw.) laut Android-16-CDD (https://source.android.com/docs/compatibility/16/android-16-cdd, zitiert in MEDIEN-RECHERCHE.md, Anhang C). Ein Plattform-Decoder ist nicht überall vorhanden. Ordo bringt LibRaw (LGPL-2.1) und libheif/libavif/libjxl mit, damit das Ergebnis auf jedem Gerät gleich ist. Vorbild für die Codec-Plugins: Fossify Gallery (GPL-3.0) und ReFra (Apache-2.0), beide laut MEDIEN-RECHERCHE.md.
4. **Ehrlich nicht-destruktiv.** Das Original bleibt unverändert, Bearbeitungen liegen als Rezept (JSON-Operationsliste) daneben. Ob die Marktführer das so umsetzen, habe ich nicht geprüft. (Produktidee.)
5. **KI mit Herkunftsangabe.** Jede KI-Änderung ist als Ebene mit Modellname markiert und lässt sich einzeln zurücknehmen. Samsung kennzeichnet nur mit Wasserzeichen (Quelle s. o.). (Produktidee.)

---

## c) Bausteine: Lizenz, Größe, Tempo

### Codecs und Viewer

| Baustein | Lizenz (Quelle) | Stand / Aktivität | Größe | Hinweis |
|---|---|---|---|---|
| LibRaw | LGPL-2.1 **oder** CDDL-1.0 (Doppellizenz): https://raw.githubusercontent.com/LibRaw/LibRaw/master/LICENSE.LGPL und …/LICENSE.CDDL | 1.648 Sterne, letzter Push 07.12.2026 (GitHub-API) | nicht gemessen | Nur LGPL-2.1 wählen. Kein offizielles Android-Paket geprüft; NDK-Build nötig. |
| libheif | LGPL-3.0 (Bibliothek), MIT (Beispiele): https://raw.githubusercontent.com/strukturag/libheif/master/COPYING | 2.437 Sterne, Push 24.11.2026 | nicht gemessen | HEIF gibt es ab Android 9 im Plattform-Decoder (MEDIEN-RECHERCHE.md); libheif nur für Geräte ohne Plattform-Unterstützung und für HEIC-Schreiben. |
| libavif | BSD-artig, Copyright Joe Drago: https://raw.githubusercontent.com/AOMediaCodec/libavif/main/LICENSE | 2.242 Sterne, Push 01.12.2026 | nicht gemessen | Android-Wrapper: avif-coder, MIT, 3.0.2 vom 15.11.2026 (https://github.com/awxkee/avif-coder, GitHub-API) |
| libjxl | BSD-3-Clause (https://github.com/libjxl/libjxl, GitHub-API) | 3.892 Sterne, Push 10.12.2026 | nicht gemessen | Android-Wrapper jxl-coder, Apache-2.0, 2.6.1 (https://github.com/awxkee/jxl-coder, GitHub-API). Plattform-Decoder für JPEG XL nicht belegt (MEDIEN-RECHERCHE.md). |
| libultrahdr | MIT **oder** Apache-2.0: https://raw.githubusercontent.com/google/libultrahdr/main/LICENSE | 366 Sterne, Push 10.12.2026 | nicht gemessen | Für Ultra HDR in Dateien, die die Plattform nicht lesen kann. Die Plattform zeigt Ultra HDR ab API 34 (https://developer.android.com/media/grow/ultra-hdr, zitiert in MEDIEN-RECHERCHE.md). |
| ZoomImage | Apache-2.0 (MEDIEN-RECHERCHE.md, Anhang C; RAW/panpf/zoomimage) | 1.7.0 vom 28.09.2026 | – | Kacheln für sehr große Bilder, EXIF-Drehung. Gain-Map-Verlust bei Coil ist laut Repo-Recherche offen. |
| ExifInterface | Plattform/AndroidX (Apache-2.0) | stabil 1.4.2 (03.12.2025) | – | Lesen auch HEIC und AVIF; Schreiben nur JPEG, PNG, WebP (https://developer.android.com/reference/androidx/exifinterface/media/ExifInterface, zitiert in MEDIEN-RECHERCHE.md) |

Vermeiden: subsampling-scale-image-view (letzter Release 2020, Push 2024; MEDIEN-RECHERCHE.md, Anhang C).

### Bearbeitungs-Engine

- **OpenCV**, Apache-2.0 (https://github.com/opencv/opencv, GitHub-API, 91.977 Sterne, Push 10.12.2026). Deckt Histogramm, Gradationskurven per Lookup-Table, Faltungsfilter, Morphologie und Kanten ab. Die Operationen selbst sind Eigenbau; ein fertiges Ebenen- und Masken-Backend habe ich nicht gefunden.
- LUTs (.cube): Format nicht in dieser Runde geprüft. Offen.
- Nicht-destruktive Engine mit Ebenen: **kein geprüfter Open-Source-Baustein**. Das ist die größte Eigenbau-Stelle.

### KI-Modelle und Laufzeiten

| Aufgabe | Kandidat | Lizenz (Quelle) | Tempo (Quelle) | Gewicht |
|---|---|---|---|---|
| Freistellen | rembg (MIT, https://github.com/danielgatis/rembg, GitHub-API, Push 10.12.2026) mit BiRefNet (Modell-Lizenz MIT laut https://huggingface.co/ZhengPeng7/BiRefNet, Suchtreffer) | Code MIT; Modellgewichte je einzeln prüfen | nicht auf Telefon gemessen | nicht gemessen |
| Freistellen, interaktiv | MobileSAM (Apache-2.0, https://github.com/ChaoningZhang/MobileSAM, GitHub-API) | Apache-2.0 | Paper: ca. 10 ms auf GPU (https://arxiv.org/abs/2306.14289). Qualcomm-NPU-Encoder: ca. 41–172 ms, Decoder 2–3 ms (https://huggingface.co/qualcomm/MobileSam, Suchtreffer). RepViT-SAM berichtet, MobileSAM laufe wegen Speicherbedarf nicht auf einem iPhone 12 (https://arxiv.org/pdf/2312.05760, Suchtreffer). | nicht gemessen |
| Objekt entfernen | LaMa (Apache-2.0, https://github.com/advimman/lama, GitHub-API) | Apache-2.0 (Code); Gewichte nach Repo-Lizenz prüfen | Qualcomm-Messung, 512×512, NPU: 74,6 ms Galaxy S23, 50,6 ms S24, 48,3 ms Snapdragon 8 Elite (https://huggingface.co/qualcomm/LaMa-Dilated, Suchtreffer). Die Karte zeigt zugleich „not supported on any mobile chipset“ in einer Momentaufnahme (https://aihub.qualcomm.com/mobile/models/lama_dilated, Suchtreffer). | FP16 174 MB, INT8 44 MB (Community-Konvertierung, https://huggingface.co/Mateus24232u/lama_dilated_int8, selbst gemeldet) |
| Hochskalieren | Real-ESRGAN (BSD-3-Clause, https://github.com/xinntao/Real-ESRGAN, GitHub-API) mit ncnn (BSD-3-Clause, https://raw.githubusercontent.com/Tencent/ncnn/master/LICENSE.txt) | BSD-3 | Android-Zeit mit ncnn nicht gefunden. Einziger Android-Wert: MNN-App SuperImage, 1920×1080 auf 3840×2160 in ca. 3 min auf Snapdragon 855 (https://github.com/Chen1Plus/SuperImage, Suchtreffer). Qualcomm-NPU-Modell bei 128×128 ca. 66 ms (https://huggingface.co/qualcomm/Real-ESRGAN-x4plus, Suchtreffer). | Real-ESRGAN: letzter Push 06.08.2024. Pflege beobachten. |
| Rauschen | NAFNet (MIT, https://raw.githubusercontent.com/megvii-research/NAFNet/main/LICENSE) | MIT | nicht belegt | nicht belegt; letzter Push 03.07.2024 |
| Gesichter finden | YuNet (MIT, https://github.com/opencv/opencv_zoo/tree/main/models/face_detection_yunet, Lizenz laut Modell-README) | MIT | 160×120: 1,45 ms Intel-CPU, 6,22 ms Raspberry-Pi-CPU (opencv_zoo-Benchmark, Suchtreffer) | ca. 0,2 MB (Schätzung aus 228 KB ONNX, Suchtreffer) |
| Gesichter gruppieren | SFace (Apache-2.0, https://github.com/opencv/opencv_zoo/tree/main/models/face_recognition_sface, Lizenz laut Modell-README) | Apache-2.0 | nicht gemessen | nicht gemessen |
| Semantische Suche | MobileCLIP: Code MIT (https://github.com/apple/ml-mobileclip/blob/main/LICENSE). **Modelle nur „sole purpose of scientific research“** (https://raw.githubusercontent.com/apple/ml-mobileclip/main/LICENSE_MODELS) | Modelle: nicht für Produkt | S0: 11,4 ms Bild + 42,4 ms Text, Gerät nicht genannt (https://huggingface.co/pcuenq/MobileCLIP-S0, Suchtreffer) | – |
| Semantische Suche (Alternative) | SigLIP: Code Apache-2.0 (https://github.com/google-research/big_vision, GitHub-API) | Gewichte-Lizenz **nicht geprüft** | nicht gemessen | nicht gemessen |
| Bildbeschreibung und Suche per Frage | Qwen3.5-4B (Text, Bild, Video laut https://www.jetson-ai-lab.com/models/qwen3-5-4b/, Suchtreffer); llama.cpp (MIT, https://github.com/ggml-org/llama.cpp, GitHub-API) | Qwen-Lizenz **nicht geprüft** | nicht gemessen | Vision-Projektor (mmproj) 0,67 GB laut Community-GGUF (https://huggingface.co/unsloth/Qwen3.5-4B-GGUF, Suchtreffer). Vision-Unterstützung im offiziellen llama.cpp nicht belegt. |

Modelle **nicht verwenden**, bis die Lizenz geklärt ist:
- InsightFace-Modelle: Code MIT, Modelle und Trainingsdaten nur für nicht-kommerzielle Forschung (https://github.com/deepinsight/insightface, README, Abschnitt License).
- EdgeFace: CC BY-NC-SA 4.0 (https://huggingface.co/Idiap/EdgeFace-Base).
- MobileCLIP-Modelle (siehe oben).
- RMBG-2.0 (in rembg als Option): Lizenz in dieser Runde nicht geprüft.

Karte: osmdroid (Apache-2.0, Push 20.11.2024) und MapLibre Native (BSD-2-Clause, Push 10.12.2026). Die Nutzungsrichtlinien für OSM-Kacheln habe ich nicht geprüft.

---

## d) KI-Einsätze auf 4–8 GB

| Einsatz | Empfehlung | Begründung |
|---|---|---|
| Freistellen | rembg-Modelle auf CPU oder NNAPI, nur auf Abruf | Ein Modell gleichzeitig; Ergebnis cachen |
| Objekt entfernen | LaMa, INT8, nur auf Abruf, Eingabe als Ausschnitt | Der Rand um die Markierung reicht; ganze Bilder brauchen mehr Speicher (RETHINED, arXiv, sagt: LaMa hat Probleme mit hoher Auflösung, https://arxiv.org/html/2503.14757v1) |
| Hochskalieren | Real-ESRGAN über ncnn, Kacheln | Speicher über Kachelgröße steuerbar; Zeit erst auf Gerät messen |
| Rauschen | NAFNet nur, wenn Messung besser als Plattform-Entrauschen | Keine Zahlen |
| Gesichter | YuNet und SFace | Klein, schnell, MIT/Apache |
| Suche | Erst Lizenz klären, dann Index pro Bild einmal berechnen, im Hintergrund | Index muss schnell ergänzbar sein |
| Bildunterschrift | Qwen3.5-4B mit Projektor, nur wenn Gerät genug Speicher hat | Speicherbedarf nicht gemessen; 4–8 GB knapp |

Ein Modell pro Zeit: Die Bibliothek lädt auf Abruf und gibt den Speicher wieder frei. Gemessene Peak-Werte fehlen völlig.

---

## e) Risiken

1. **Lizenz:** InsightFace, EdgeFace und MobileCLIP fallen aus. Gewichte von SigLIP und Qwen3.5 sind offen. Ohne Prüfung keine Auslieferung.
2. **Eigenbau-Engine:** Ebenen, Masken und nicht-destruktive Pipeline gibt es nicht fertig. Das ist der größte Zeitfresser.
3. **Viewer-Fehler:** Coil verliert Ultra-HDR-Gain-Maps bei Hardware-Dekodierung (MEDIEN-RECHERCHE.md, Issue offen).
4. **Plattform-Lücken:** JPEG XL ist nicht im Plattform-Decoder belegt. RAW-Pflicht im CDD 16 gilt nur für Geräte, die diese Version erfüllen.
5. **Pflege:** Real-ESRGAN letzter Push August 2024; NAFNet Juli 2024; subsampling-scale-image-view seit 2024 ohne Pflege.
6. **NPU-Bindung:** Die schnellsten Zahlen stammen aus Qualcomm-NPU-Pfaden. Die QNN-Laufzeit hat laut dieser Runde keine geprüfte Lizenz; sie darf nicht Pflicht sein.
7. **APK-Größe:** Native Libs (LibRaw, libheif, libavif, libjxl, ncnn) plus Modelle (LaMa 44–174 MB) wachsen stark. Jeder Baustein muss den APK-Zuwachs messen, wie in MEDIEN-RECHERCHE.md gefordert.
8. **Akku und Hitze:** Nicht belegt. Auf Tab S9 Ultra und Pixel messen, bevor ein KI-Schritt als Standard gilt.
9. **Konkurrenz zu Google Fotos:** Google hat die Such- und Karten-Features. Der Vorsprung ist Offline-Betrieb, nicht die Funktion selbst.

---

## f) Phasenplan mit prüfbaren Zielen

**Phase 1 – Galerie und Viewer (ohne KI)**
- Alben, Zeitleiste (nach Datum), Karte mit offline-Kacheln, Suche nach Name und Datum.
- Viewer: ZoomImage, Plattform-Decoder, Fallbacks libheif/libavif/jxl-coder, LibRaw für RAW.
- Prüfung: Testbibliothek mit JPEG, PNG, HEIC, AVIF, JPEG XL, DNG, ARW, CR2, NEF, Ultra-HDR-JPEG. Jede Datei öffnet, Drehung stimmt (EXIF), Ultra HDR zeigt HDR nur auf HDR-Geräten. Ziel: 100 % der Testdateien öffnen auf API 24, 28, 34 und 36.

**Phase 2 – Nicht-destruktive Bearbeitung (Basis)**
- Operationsliste (JSON), Original unverändert, Kurven, Tonwerte, HSL, Weißabgleich, Zuschnitt, Drehung.
- Prüfung: Rezept speichern und laden ergibt identisches Bild (Byte-gleich). Jede Operation hat einen Unit-Test mit Referenzbild. Export in JPEG und PNG.

**Phase 3 – Masken, Retusche, Ebenen, LUTs, Stapel**
- Pinsel- und Verlaufsmasken, Ebenen mit Deckkraft, Stapelbearbeitung mit Kopieren und Einfügen.
- Prüfung: Ebenen-Reihenfolge und Masken per Golden-Image-Test. Stapel mit 500 Bildern ohne Absturz; Speicherverlauf im Profiler flach.

**Phase 4 – KI, nach Lizenzklärung, ein Modell je Schritt**
- Reihenfolge: Freistellen (rembg/MobileSAM) → Objekt entfernen (LaMa) → Hochskalieren (Real-ESRGAN/ncnn) → Gesichter (YuNet/SFace) → Rauschen (NAFNet, nur wenn besser) → Suche → Bildunterschrift.
- Prüfung pro Modell: Lizenzdatei im Repo, APK-Zuwachs, Zeit und Peak-Speicher auf dem 4-GB-Gerät und auf dem Tab, Ergebnis mit Referenzbild.

**Phase 5 – Härtung**
- Speicher- und Akkutest über 30 Minuten Bearbeitung, Absturz-Test bei wenig RAM.
- Ziel 2.0.0 (VISION.md): jede Logik getestet, keine offenen Fehler.

---

## g) Testansatz

- **Unit:** jede Bildoperation mit kleinen Referenzbildern. Die Ausgabe wird mit einer Toleranz verglichen (Schwelle festlegen und dokumentieren; hier keine Quelle, Vorschlag).
- **Rezept-Round-Trip:** Rezept speichern, neu laden, Byte-Vergleich.
- **Formatmatrix:** automatisierter Lauf über die Testbibliothek auf allen Testgeräten.
- **KI:** pro Modell Eingabe-Ausgabe-Referenz, Zeit und Peak-Speicher gemessen. Ergebnis als Tabelle im Repo.
- **Lizenz-Check:** Skript, das alle eingebundenen Bibliotheken und Modelle gegen eine Liste erlaubter Lizenzen prüft. Schlägt bei jeder neuen Abhängigkeit an. (Vorschlag.)
- **Geräte:** Tab S9 Ultra und Pixel als Referenz; ein 4-GB-Gerät für Speicher-Grenzen. Alles mit Screenshot und Messwerten belegen, nicht mit Aussagen.

---

## Nicht geprüft / Lücken

- Lightroom-Kurven auf Android: nicht belegt.
- Samsung- und Google-Galerie: Alben, Zeitleiste und Gesichter nicht im Detail.
- Adobe helpx (403): alle Adobe-Aussagen nur über Suchtreffer.
- Gerätezeiten für ncnn, NAFNet, Qwen3.5-Bildunterschrift, rembg: nicht gemessen.
- Lizenzen von SigLIP-, Qwen3.5- und RMBG-2.0-Gewichten: nicht geprüft.
- OSM-Kachel-Nutzungsrichtlinien: nicht geprüft.
