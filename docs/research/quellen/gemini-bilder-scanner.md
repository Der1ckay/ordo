# Technische Recherche & Architektur-Blueprint: Ordo Module 1.1 (Ordo Bilder) & 1.4 (Ordo Scanner)

> **Kontext:** [Ordo](https://github.com/BEKO2210/ordo) ist eine Open-Source-All-in-One-Android-App (**GPL-3.0**, Kotlin, Android Views, On-Device-KI via [`llama.cpp`](https://github.com/ggml-org/llama.cpp) + [`Qwen3.5-4B`](https://huggingface.co/Qwen/Qwen3.5-4B), Media3 + FFmpeg, werbe- und trackingfrei). Alle unten genannten Lizenzen wurden gegen die **GPL-3.0**-Kompatibilität ([GNU License List](https://www.gnu.org/licenses/license-list.html)) und F-Droid-Tauglichkeit geprüft.

---

## (a) Wettbewerbsanalyse: Funktionsumfang, Stärken & Schwachstellen

### 1. Fotostudio & Galerie (Referenz für Modul 1.1 „Ordo Bilder“)

| App | Kernfunktionen & Stärken | KI-Features (Stand 2025/2026) | Paywall, Lock-in & Datenschutz-Nachteile |
| :--- | :--- | :--- | :--- |
| **Adobe Lightroom Mobile** ([Adobe](https://www.adobe.com/products/photoshop-lightroom/mobile.html)) | Nicht-destruktiver RAW/DNG-Workflow, Gradationskurven, HSL/Color Grading, Adaptive Presets, selektive Masken (Subjekt, Himmel, Hintergrund, Pinsel, Verläufe), Lens Blur (Tiefenkarte), HDR-Bearbeitung, Cloud-Sync ([Adobe Help](https://helpx.adobe.com/lightroom-cc/using/edit-photos-mobile-android.html)). | **Generative Remove** (Adobe Firefly, mehrere Varianten), lokale KI-Maskierung & AI Denoise ([Adobe Generative Remove](https://helpx.adobe.com/lightroom-cc/using/remove-objects.html)). | Abo-Pflicht für RAW, Masken, Healing & Cloud: Mobile-Only ca. **4,99 $/Monat**, Lightroom-Plan (1 TB) ca. **11,99–14,99 $/Monat**, Photography-Plan ca. **19,99 $/Monat**; Generative Remove verbraucht monatliche **Generative Credits** (z. B. 250/Monat im Basis-Plan) und erfordert Cloud-Upload ([Adobe Plans](https://www.adobe.com/creativecloud/plans.html)). |
| **Snapseed (Android)** ([Google Play](https://play.google.com/store/apps/details?id=com.niksoftware.snapseed)) | Komplett kostenlos, werbe- und abofrei, >30 Tools, nicht-destruktive Ebenen („Stacks“), selektive U-Point-Kontrollpunkte, Healing, Perspektivkorrektur. Seit dem großen Android-Revamp (v4.0/4.1+) deutlich erweiterte **RAW-Engine** (DNG, ARW, RAF, NEF, CR3, ORF, PEF), **3D-LUT-Import** (`.cube`, `.png`), `.xmp`-Presets, Film-Simulationen (Halation, Bloom, Grain), In-Tool Undo/Redo und integrierte Snapseed-Kamera ([9to5Google](https://9to5google.com/), [Snapseed Support](https://support.google.com/snapseed)). | **Smart Masking** (1-Tap-Subjekt-/Hintergrund-Isolation), klassische lokale Algorithmen ohne generative Cloud-KI ([Snapseed Support](https://support.google.com/snapseed)). | Keine echte Galerie-/Albenverwaltung, keine Gesichtserkennung oder semantische Suche, kein Batch-Editing, keine tiefgehende KI-Inpainting/Super-Resolution/Denoise-Pipeline, proprietärer Closed-Source-Code von Google. |
| **Samsung Gallery & Photo Assist** ([Samsung Support](https://www.samsung.com/support/apps/how-to-use-photo-assist-to-edit-photos-on-samsung-galaxy-devices/)) | Sehr schnelle System-Galerie mit Alben, Stories, Gesichtserkennung, Tag-Suche, Papierkorb, **Remaster** (1-Tap-Schärfung/Rausch-/Reflexionsreduktion), **Object Eraser** (inkl. Schatten- & Reflexionsentfernung), nahtlose Verknüpfung mit Expert RAW ([Samsung Support](https://www.samsung.com/support/apps/how-to-use-photo-assist-to-edit-photos-on-samsung-galaxy-devices/)). | **Galaxy AI Photo Assist / Generative Edit** (Objekte verschieben/löschen, Outpainting beim Geraderichten, **Sketch to Image**, ab One UI 8.x / S26 multimodale Text-Prompt-Bearbeitung) ([Samsung Newsroom](https://news.samsung.com/)). | **Exklusiv auf Samsung-Galaxy-Geräten** (neuere Features an Flaggschiff-Hardware gebunden); Generative Edit erfordert **Samsung-Konto + Internetverbindung** und stempelt ein **nicht entfernbares KI-Wasserzeichen** in die Bildecke ([Samsung Support](https://www.samsung.com/support/apps/how-to-use-photo-assist-to-edit-photos-on-samsung-galaxy-devices/)). |
| **Google Photos Editor** ([Google Photos Support](https://support.google.com/photos/)) | Überarbeitete Editor-UI (Kategorien *Actions*, *Lighting & Color*, *AI Suggestions*), Ultra-HDR-Support, Portrait Light, Photo Unblur, Gesichtsgruppierung, mächtige Cloud-Suche (*Ask Photos*) ([Google Blog](https://blog.google/products/photos/)). | **Magic Editor** (Verschieben, Skalieren, Auto Frame), **Magic Eraser**, **Reimagine** (Text-Prompt-Szenenänderung), **Best Take** (Gesichtsausdrücke aus Serienbildern tauschen) ([Google Photos Support](https://support.google.com/photos/)). | Starke **Cloud-Bindung** (Google-Konto, Backup-Zwang für viele KI-Tools), **Pixel-Exklusivität** für Features wie *Best Take*, automatische **SynthID-/C2PA-Wasserzeichen** bei KI-Edits, kein vollwertiger Pro-RAW-Entwickler (Kurven/HSL/LUTs fehlen), Datenschutzbedenken durch Google-Cloud-Verarbeitung ([Google Blog](https://blog.google/products/photos/)). |

### 2. Dokumentenscanner & OCR (Referenz für Modul 1.4 „Ordo Scanner“)

| App | Kernfunktionen & Stärken | OCR & Automatisierung | Paywall, Lock-in & aktueller Status (2026) |
| :--- | :--- | :--- | :--- |
| **Adobe Scan** ([Adobe](https://www.adobe.com/acrobat/mobile/scanner-app.html)) | Automatische Kantenerkennung & Auslösung, Perspektivkorrektur, Buchmodus (Doppelseiten-Split), ID-/Visitenkarten-Modus, Bereinigung von Flecken/Falten/Fingern, PDF- & JPEG-Export ([Adobe Help](https://helpx.adobe.com/acrobat/using/recognize-text-scanned-documents.html)). | Durchsuchbare PDFs via Cloud-OCR, automatische Kontakterkennung auf Visitenkarten ([Adobe Help](https://helpx.adobe.com/acrobat/using/recognize-text-scanned-documents.html)). | **Adobe-Konto-Zwang & Cloud-First-Speicherung** (Adobe Document Cloud); **Free-Tier limitiert OCR auf max. 25 Seiten pro Datei** (Premium erhöht auf **100 Seiten**), Word/Excel/PPT-Export, Passwortschutz und Dateikombination hinter Paywall ([Adobe Help](https://helpx.adobe.com/acrobat/using/recognize-text-scanned-documents.html)). |
| **Microsoft Lens (ehem. Office Lens)** ([Microsoft Support](https://support.microsoft.com/en-us/office/retirement-of-microsoft-lens-57321ee9-8a4a-4170-8d5c-92b2fc3f430f)) | War der Goldstandard für kostenlose, werbefreie Scans mit dedizierten Modi (*Whiteboard*, *Dokument*, *Visitenkarte*, *Foto*), hervorragender Glanz-/Schattenentfernung auf Whiteboards, **Immersive Reader** (Vorlesefunktion) und Export nach PDF/Word/PowerPoint/OneNote. | Lokale/Cloud-OCR, Handschrifterkennung in OneNote, Visitenkarten-Parsing. | **OFFIZIELL EINGESTELLT (2026)!** Ankündigung Sept. 2025, aus Google Play & App Store entfernt am **09.02.2026**, Scan-Funktion komplett deaktiviert am **09.03.2026** ([Microsoft Support](https://support.microsoft.com/en-us/office/retirement-of-microsoft-lens-57321ee9-8a4a-4170-8d5c-92b2fc3f430f)). Nachfolger (OneDrive / M365 Copilot) erzwingen Cloud-Sync und streichen lokales Speichern sowie den Immersive Reader. **Riesige Marktlücke für Ordo!** |

---

## (b) Killer-Features, mit denen Ordo alle Konkurrenten schlägt

Ordos entscheidender Vorteil ist nicht nur „kein Abo“, sondern die **einheitliche lokale Systemarchitektur** aus Dateimanager, verschlüsseltem Vault, Backup, `Qwen3.5-4B` (multimodales VLM via `llama.cpp`), Media3/FFmpeg, PDF-Suite, Notizen und Ordo Bridge (MCP).

### Modul 1.1 – Ordo Bilder (Fotostudio)
1. **100 % Offline Pro-RAW + Nicht-Destruktiver Sidecar-Workflow (`.xmp` / JSON-Edit-Graph):**
   - Volle RAW-Entwicklung (DNG, CR2/CR3, NEF, ARW, RAF, ORF via `LibRaw`) + 16-Bit-Linear-GPU-Pipeline + **Android Ultra HDR (Gainmap)** ([`libultrahdr`](https://github.com/google/libultrahdr)) + **3D-LUT-Import (`.cube`)** + automatische Objektivkorrektur ([`Lensfun`](https://github.com/lensfun/lensfun)).
   - Im Gegensatz zu Lightroom/Google Photos werden Edits als offene, nicht-destruktive JSON/XMP-Rezepte neben der Originaldatei im echten Dateisystem gespeichert — kein proprietärer Katalog-Lock-in, direkt sicherbar über Ordo Backup.
2. **Wasserzeichenfreies, unlimitiertes On-Device-KI-Studio ohne Cloud & Credits:**
   - **Tap-to-Mask & Magic Eraser:** Kombination aus [`MobileSAM`](https://github.com/ChaoningZhang/MobileSAM) / [`SAM 2 Tiny`](https://github.com/facebookresearch/sam2) (1-Tap-Segmentierung) + [`MI-GAN`](https://github.com/Picsart-AI-Research/MI-GAN) (Instant-Vorschau in ~6 ms) / [`LaMa`](https://github.com/advimman/lama) (High-Quality-Export) — kein Samsung-Wasserzeichen, keine Adobe-Credits, keine Cloud-Uploads.
   - **Realistisches Depth-Bokeh & Relighting:** Monokulare Tiefenkarte via [`Depth Anything V2 Small`](https://github.com/DepthAnything/Depth-Anything-V2) (Apache 2.0) für nachträglichen Lightroom-ähnlichen Lens-Blur mit wählbarem Fokuspunkt & Blendenform.
   - **On-Device Upscaling & Denoise:** Kachelbasiertes 4×-Upscaling ([`Real-ESRGAN`](https://github.com/xinntao/Real-ESRGAN) `realesr-general-x4v3`) & Blind-Denoising ([`SCUNet`](https://github.com/cszn/SCUNet)) komplett lokal auf Vulkan-GPU/NPU.
3. **Lokale Semantische Galerie-Suche & „Ask My Photos“ ohne Google-Cloud:**
   - Indizierung mit [`SigLIP 2`](https://arxiv.org/abs/2502.14786) (Apache 2.0, multilingual!) + lokales Gesichts-Clustering mit [`YuNet` + `SFace`](https://github.com/opencv/opencv_zoo) (MIT) in lokaler SQLite/Vektor-DB.
   - Tiefenfragen („Zeige alle Kassenbons vom Italien-Urlaub“ oder „Beschreibe das Bild für Alt-Text“) direkt durch Ordos bereits vorhandenes multimodales **`Qwen3.5-4B` VLM** (`llama.cpp` + `mmproj`, [Apache 2.0](https://huggingface.co/Qwen/Qwen3.5-4B)).
4. **Privacy-First-Features & Ordo-Ökosystem-Synergien:**
   - **1-Tap-EXIF/GPS-Scrubber beim Teilen** (via [`Exiv2`](https://github.com/Exiv2/exiv2)) + **AI-Face/Kennzeichen-Auto-Blur** (YuNet + OCR-Boxen) vor dem Versenden.
   - **Nahtlose Vault-Galerie:** Verschlüsselte private Alben liegen direkt in Ordo Vault (unsichtbar für Android `MediaStore` und andere Apps) — inkl. KI-Suche & Bearbeitung direkt im entsperrten RAM ohne unverschlüsselte Temp-Dateien.
   - **Ordo-Batch-Engine & MCP-Bridge (1.7):** „Entwickle alle 80 RAWs mit Preset X, skaliere auf 2048 px, entferne GPS-Daten und verschiebe in Ordner Y“ — manuell oder per bestätigtem MCP-Tool-Aufruf vom Desktop-Agenten.

### Modul 1.4 – Ordo Scanner (Der legitime Open-Source-Erbe von Microsoft Lens)
1. **Echte 3D-Buch- & Knitter-Entzerrung (Neural Dewarping):**
   - Während Standard-Scanner nur 4-Eck-Perspektivtransformationen (`warpPerspective`) können, entzerrt Ordo gewölbte Buchseiten und zerknitterte Belege mittels **[`UVDoc`](https://github.com/tanguymagne/UVDoc)** (MIT, ~8M Parameter, [arXiv:2302.02887](https://arxiv.org/abs/2302.02887)) + automatischem Doppelseiten-Split und Fingerentfernung (über `MI-GAN`).
2. **Unlimitierte Offline-OCR (keine 25-Seiten-Grenze) + Hybrid-VLM-Intelligenz:**
   - **Stufe 1 (Echtzeit / Batch):** [`PP-OCRv5` Mobile](https://github.com/PaddlePaddle/PaddleOCR) (Apache 2.0, ~21,7 MB gesamt, 80,15 % gewichtete Genauigkeit inkl. Handschrift & Mehrsprachigkeit, [arXiv:2507.05595](https://arxiv.org/abs/2507.05595)) erzeugt blitzschnell **durchsuchbare PDF/A-Dateien** mit unsichtbarem Textlayer für beliebig viele Seiten (100+ Seiten ohne Paywall).
   - **Stufe 2 (Semantische Extraktion via `Qwen3.5-4B`):** Aus Rechnungen, Briefen, Verträgen, Tabellen oder Visitenkarten extrahiert Ordo komplett lokal **strukturiertes JSON / Markdown / CSV / vCard** (Betrag, MwSt., IBAN, Fälligkeitsdatum, Fristen) und übergibt es direkt an **Ordo Notizen (1.3)**, **Ordo PDF-Suite (1.2)** oder den **EPC-QR-Code-Überweisungsassistenten**.
3. **Whiteboard- & Tafel-Modus + Offline-Vorlesefunktion:**
   - Schließt die durch das Microsoft-Lens-Ende gerissene Lücke: Spektrale Reflexions-/Schattenentfernung (morphologische Hintergrund-Division in OpenCV), Export als scharfe Vektor/PNG/PDF-Folie und direkte Übergabe an Android TTS / Ordo Notizen.
4. **Universal-QR- & Barcode-Power-Scanner mit Sicherheits-Check:**
   - [`ZXing-C++`](https://github.com/zxing-cpp/zxing-cpp) (Apache 2.0, 5–50× schneller als Java-ZXing) liest alle 1D/2D-Codes inkl. **SEPA/EPC-QR (GiroCode)**, **WLAN-QR**, **vCard**, **GS1-DataMatrix**, **Aztec/PDF417** (Bahntickets/Bordkarten) — mit lokaler Phishing-/URL-Vorschau (ohne automatisches Öffnen!) und optionaler Öffnung im **Ordo Private Browser (1.6)**.
5. **Automatisierte Ablage-Regeln („Paperless-on-Phone“):**
   - `Qwen3.5-4B` schlägt automatisch Dateiname (`2026-12-11_Stadtwerke_Rechnung_84.20EUR.pdf`), Tags und Zielordner (oder direkt **Ordo Vault** bei Ausweisen/Arztbriefen) vor — 100 % offline, DSGVO-konform.

---

## (c) Open-Source-Android-Bausteine & On-Device-KI-Modelle

### 1. Lizenz-Compliance & F-Droid-Check (GPL-3.0-Kompatibilität)

Laut [FSF/GNU-Lizenzliste](https://www.gnu.org/licenses/license-list.html) sind **Apache 2.0**, **MIT**, **BSD-3-Clause**, **LGPL-2.1/3.0** und **GPL-2.0+** vollständig mit **GPL-3.0** kombinierbar. **Nicht kompatibel (Ausschlussliste für Ordo!):**
- **`Google ML Kit Document Scanner` / `play-services-mlkit-*`** ([Google Developers](https://developers.google.com/ml-kit/vision/doc-scanner)): Proprietäre Google-Play-Services-Binaries — bricht GPL-3.0-Reinform & F-Droid-Inklusion.
- **`EdgeSAM`** ([`chongzhou96/EdgeSAM`](https://github.com/chongzhou96/EdgeSAM)): **NTU S-Lab License 1.0 (nur nicht-kommerziell)** — unvereinbar mit GPL-3.0.
- **`RMBG-1.4`** ([`briaai/RMBG-1.4`](https://huggingface.co/briaai/RMBG-1.4)): **CC BY-NC 4.0 (nicht-kommerziell)** — unvereinbar mit GPL-3.0.
- **`Depth Anything V2` Base/Large/Giant** ([`DepthAnything/Depth-Anything-V2`](https://github.com/DepthAnything/Depth-Anything-V2)): **CC BY-NC 4.0** — **nur `Small` ist Apache 2.0!**
- **`NAFNet` vortrainierte Checkpoints** ([`megvii-research/NAFNet`](https://github.com/megvii-research/NAFNet)): Code ist MIT, aber Checkpoints unterliegen Megvii-Forschungsbeschränkungen (*All Rights Reserved*-Hinweise).
- **Proprietäre NPU-SDK-Blobs (z. B. Qualcomm QNN/QAIRT Runtime-Binaries):** Dürfen nicht in den reinen FOSS/F-Droid-Build gebündelt werden. Lösung: Standard-FOSS-Build nutzt **Vulkan / OpenCL / XNNPACK / OS-NNAPI** (System-Library-Ausnahme der GPL-3.0); optionale NPU-Beschleunigung nur über dynamisches Laden von System-Bibliotheken oder separaten Non-FOSS-Flavor.

---

### 2. Android-Core-Bausteine (Kotlin + Views + C++ NDK)

| Bereich | Empfohlene Bibliothek / API | Version (Stand 2026) | Lizenz | GPL-3.0-komp.? | Footprint & technischer Nutzen | Quelle |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Bildladen & Caching (Views)** | **Coil 3** (`coil-kt/coil`) | `3.6.3` | Apache 2.0 | Ja | Kotlin-Coroutines-nativ, `ImageView.load()`, eigener Disk-/Memory-Cache, Decoder-Plugins (RAW/HEIF/JXL) | [GitHub](https://github.com/coil-kt/coil) |
| **Deep-Zoom & Tiling (Views)** | **Subsampling Scale Image View** | AndroidX-Fork | Apache 2.0 | Ja | Natives Android-`View`-Widget für 50–200-MP-Fotos ohne `OutOfMemoryError` via Kachel-Decoding | [GitHub](https://github.com/davemorrissey/subsampling-scale-image-view) |
| **GPU-Shader-Editor-Pipeline** | **OpenGL ES 3.0 / Vulkan** + **Android AGSL (`RuntimeShader`)** | API 24+ (GLES3) / API 33+ (AGSL) | AOSP / Apache 2.0 | Ja | Echtzeit-60-FPS-Editing (Belichtung, Kurven, HSL, 3D-LUT, Vignette, Schärfen) auf 16-Bit-Float-Texturen (`RGBA16F`) | [Android Docs](https://developer.android.com/develop/ui/views/graphics/agsl) |
| **RAW-Entwicklung** | **LibRaw** | `0.22.x` | LGPL-2.1 / CDDL-1.0 | Ja (LGPL-2.1) | Dekodiert DNG, CR2/CR3, NEF, ARW, RAF, ORF, PEF inkl. Demosaicing (AHD/DHT) über Android NDK | [GitHub](https://github.com/LibRaw/LibRaw) |
| **Ultra HDR (Gainmap)** | **libultrahdr** | `2.0.2` | Apache 2.0 | Ja | Google-Referenz-Codec für ISO 21496-1 / Android-14+-Ultra-HDR-JPEGs (SDR + HDR Gainmap) | [GitHub](https://github.com/google/libultrahdr) |
| **Moderne Bildformate** | **libheif** / **libjxl** | `1.19.x` / `0.11.x` | LGPL-3.0 / BSD-3-Clause | Ja | HEIC/AVIF- sowie JPEG-XL-Decoding/-Encoding via NDK | [libheif](https://github.com/strukturag/libheif), [libjxl](https://github.com/libjxl/libjxl) |
| **Objektivkorrektur** | **Lensfun** | `0.3.4` | LGPL-3.0 (Lib) / CC-BY-SA-3.0 (DB) | Ja | Verzeichnung, chromatische Aberration & Vignettierung anhand von EXIF-Kamera-/Objektivdaten | [GitHub](https://github.com/lensfun/lensfun) |
| **EXIF / IPTC / XMP** | **Exiv2** + AndroidX `ExifInterface` | `0.28.9` | GPL-2.0+ / Apache 2.0 | Ja | Vollständiges Lesen, Schreiben, Sidecar-`.xmp` und Privacy-Scrubbing für JPEG, RAW, TIFF, PNG, WebP | [GitHub](https://github.com/Exiv2/exiv2) |
| **Klassische CV & Bildfilter** | **OpenCV Android SDK** | `5.1.0` (4.5+ Apache 2.0) | Apache 2.0 | Ja | Kanten-/Konturerkennung, Homographie (`warpPerspective`), adaptive Binarisierung, Whiteboard-Schattenentfernung | [GitHub](https://github.com/opencv/opencv) |
| **Kamera-Pipeline** | **AndroidX CameraX** | `1.4.x` / `1.5.x` | Apache 2.0 | Ja | Lifecycle-sichere `PreviewView` (Views!), `ImageAnalysis` (YUV_420_888 Zero-Copy für Live-Scanner & QR), `ImageCapture` | [Android Docs](https://developer.android.com/training/camerax) |
| **QR & Barcodes** | **ZXing-C++** (`zxing-cpp`) | `3.1.x` / `3.2.x` | Apache 2.0 | Ja | C++20-Kern, **5–50× schneller** als Java-ZXing, **<10–20 ms** pro Frame; QR/MicroQR/rMQR, DataMatrix, Aztec, PDF417, EAN/UPC, Code128, GS1 | [GitHub](https://github.com/zxing-cpp/zxing-cpp) |
| **Durchsuchbare PDF/A** | **PDFBox-Android** | `2.0.27.x` | Apache 2.0 | Ja | Erstellt mehrseitige PDFs mit eingebettetem JPEG/JBIG2-Scan + unsichtbarem OCR-Textlayer (`RenderingMode.NEITHER`) | [GitHub](https://github.com/TomRoush/PdfBox-Android) |

---

### 3. On-Device-Inferenz-Runtimes (Android NPU / GPU / CPU)

| Runtime | Lizenz | Android-Backends | Empfohlene Rolle in Ordo | Quelle |
| :--- | :--- | :--- | :--- | :--- |
| **ONNX Runtime Mobile** (`onnxruntime-android`) | MIT | CPU (XNNPACK/ARM NEON), NNAPI, optional QNN EP | **Primäre Vision-Runtime** für `MI-GAN`, `DocAligner`, `UVDoc`, `PP-OCRv5` (via RapidOCR), `MobileSAM`, `Depth Anything V2`, `SigLIP 2`, `YuNet`/`SFace` — ein einheitliches `.onnx`-Format! | [GitHub](https://github.com/microsoft/onnxruntime) |
| **ncnn** (Tencent) | BSD-3-Clause | ARM NEON CPU + **Vulkan Compute GPU** (Adreno, Mali, Xclipse) | **Spezialist für kachelbasierte Pixel-Modelle** (`Real-ESRGAN` Vulkan, `SCUNet`, sehr kleiner Binary-Footprint, keine externen Abhängigkeiten, 100 % FOSS-GPU-Beschleunigung) | [GitHub](https://github.com/Tencent/ncnn) |
| **LiteRT** (ehem. TFLite, Google AI Edge) | Apache 2.0 | XNNPACK CPU, GPU Delegate (OpenCL/GLES), `CompiledModel` NPU | Alternative für Google-native Modelle (`MediaPipe Selfie Segmenter` / `Selfie Multiclass`, `PP-OCRv5` FP16 OpenCL) | [GitHub](https://github.com/google-ai-edge/LiteRT) |
| **llama.cpp** *(bereits in Ordo!)* | MIT | ARM NEON/KleidiAI CPU + Vulkan/OpenCL GPU | Betrieb des multimodalen **`Qwen3.5-4B`** (GGUF + `mmproj`) für Foto-Q&A, OCR-Strukturierung (JSON/Rechnungen) & Auto-Tagging | [GitHub](https://github.com/ggml-org/llama.cpp) |

---

### 4. On-Device-KI-Modelle (Lizenzen, Größen & Smartphone-Benchmarks)

#### A. Segmentierung & Maskierung (Modul 1.1)

| Modell | Aufgabe | Parameter & Größe | Lizenz (verifiziert) | Smartphone-Geschwindigkeit / Benchmark | Quelle |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **MediaPipe Selfie Segmenter** | Echtzeit-Person/Hintergrund (2 Klassen, 256×256 / 144×256) | ~106K Param. / **244–454 KB** | **Apache 2.0** | Pixel 6 (End-to-End Pipeline): **33,6 ms (GPU)** / **34,2 ms (CPU)** | [MediaPipe Docs](https://ai.google.dev/edge/mediapipe/solutions/vision/image_segmenter) |
| **MediaPipe Selfie Multiclass** | 6 Klassen (Hintergrund, Haare, Gesicht, Haut, Kleidung, Accessoires; 256×256) | **16,4 MB** (FP32 `.tflite`) | **Apache 2.0** | Pixel 6: **71,2 ms (GPU)** / **217,8 ms (CPU)** — ideal für selektive Porträt-Retusche | [Hugging Face / MediaPipe](https://ai.google.dev/edge/mediapipe/solutions/vision/image_segmenter) |
| **MobileSAM** | Prompt-basierte 1-Tap-Objektmaskierung (Punkt/Box → Maske) | **10,1M Param.** / **~40,7 MB** (FP32; ~20 MB FP16) | **Apache 2.0** | ~12 ms auf Desktop-GPU; ~100–350 ms Encoder + <15 ms Decoder auf Mittelklasse-Android-GPU/CPU (Encoder läuft nur 1× pro Foto!) | [GitHub](https://github.com/ChaoningZhang/MobileSAM), [arXiv:2306.14289](https://arxiv.org/abs/2306.14289) |
| **SAM 2 / 2.1 Tiny** | Hochpräzise Objekt- & Video-Segmentierung (auch für Media3-Video-Frames) | **38,9M Param.** / **~78,1 MB** (FP16) | **Apache 2.0** (Code & Weights) | Schwerer als MobileSAM; für Flaggschiff-Smartphones (On-Demand-Download „Pro-Masking“) | [GitHub](https://github.com/facebookresearch/sam2), [arXiv:2408.00714](https://arxiv.org/abs/2408.00714) |
| **MODNet** | Echtzeit-Porträt-Alpha-Matting (feine Haar-Kanten) | **~25–50 MB** | Apache 2.0 / MIT-Ports *(Upstream-Lizenz prüfen)* | Echtzeitfähig auf mobilen GPUs/CPUs; besser für weiche Haarkanten als binäre Masken | [GitHub](https://github.com/ZHKKKe/MODNet) |
| **BiRefNet (`BiRefNet_lite`)** | Hochauflösende Freistellung (Haare/Fell/Transparenz) | >400 MB (Full), Lite kleiner | **MIT** | Zu schwer für Echtzeit auf Mittelklasse-Phones; nur optionaler „Studio-Freisteller“ auf High-RAM-Geräten | [GitHub](https://github.com/ZhengPeng7/BiRefNet) |
| *Nicht verwenden: EdgeSAM / RMBG-1.4* | *Segmentierung / BG-Removal* | *9,6M / ~170 MB* | ***NTU S-Lab NC / CC-BY-NC*** | *Ausgeschlossen wegen GPL-3.0-Inkompatibilität!* | [EdgeSAM](https://github.com/chongzhou96/EdgeSAM), [RMBG-1.4](https://huggingface.co/briaai/RMBG-1.4) |

#### B. Inpainting / Objektentfernung (Modul 1.1 & Fingerentfernung in 1.4)

| Modell | Aufgabe | Parameter & Größe | Lizenz (verifiziert) | Smartphone-Geschwindigkeit / Benchmark | Quelle |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **MI-GAN** *(Picsart AI Research, ICCV 2023)* | **Standard-Magic-Eraser für Mobile** (512×512) | **5,97M Param.** / **16–27 MB** (ONNX FP16/FP32) | **MIT** (Code & Gewichte!) | **~6 ms** bei 512×512 auf **Google Pixel 8a** (optimierter Delegate); explizit ohne Custom-CUDA-Ops für ONNX/LiteRT gebaut | [GitHub](https://github.com/Picsart-AI-Research/MI-GAN), [CVF ICCV 2023](https://openaccess.thecvf.com/content/ICCV2023/html/Sargsyan_MI-GAN_A_Simple_ICI_2023_paper.html) |
| **LaMa / LaMa-Dilated** *(WACV 2022)* | **High-Quality-Inpainting** für große Masken & periodische Strukturen (512×512) | **45,6M Param.** / **174 MB** (FP32) / ~45–90 MB (quant.) | **Apache 2.0** (Code; Places2-Trainingsdaten-Hinweis beachten) | **27–34 ms** bei 512×512 auf **Snapdragon 8 Elite NPU** (Qualcomm AI Hub); Peak-RAM bis ~385 MB; ca. 300–900 ms auf GPU/CPU | [GitHub](https://github.com/advimman/lama), [arXiv:2109.07161](https://arxiv.org/abs/2109.07161), [Qualcomm AI Hub](https://aihub.qualcomm.com/models/lama_dilated) |

#### C. Super-Resolution, Denoise & Tiefe/Bokeh (Modul 1.1)

| Modell | Aufgabe | Parameter & Größe | Lizenz (verifiziert) | Smartphone-Geschwindigkeit / Benchmark | Quelle |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Real-ESRGAN (`realesr-general-x4v3`)** | **4× Super-Resolution + regelbares Denoising (`-dn`)** | **1,21M Param.** / **4,65 MB** (FP32) / **1,25 MB** (INT8) | **BSD-3-Clause** (Code & Weights) | **~6,2 ms** pro 128×128-Tile auf QCS6490/Snapdragon-NPU (Qualcomm AI Hub); via `ncnn-vulkan` mit 256px-Tiling (~50–100 MB RAM) auf allen Android-GPUs lauffähig | [GitHub](https://github.com/xinntao/Real-ESRGAN), [arXiv:2107.10833](https://arxiv.org/abs/2107.10833), [Qualcomm AI Hub](https://aihub.qualcomm.com/models/real_esrgan_general_x4v3) |
| **QuickSRNet (Small)** | Ultra-schnelle Echtzeit-Super-Resolution (Vorschau/Video) | **33,3K Param.** / **133 KB** (FP32) / **41,7 KB** (INT8) | **BSD-3-Clause** | **<5 ms** pro 128×128-Tile auf Snapdragon NPU, <10 MB RAM | [Qualcomm AI Hub](https://aihub.qualcomm.com/models/quicksrnet_small), [GitHub](https://github.com/quic/ai-hub-models) |
| **SCUNet (`scunet_color_real_psnr`)** | **Blindes Real-World-Denoising** (High-ISO-Fotos) | **17,9M Param.** / **~72 MB** (FP32; ~36 MB FP16) | **Apache 2.0** | **~39,7–40,1+ dB PSNR** auf SIDD-Benchmark; auf Mobile zwingend mit 128×128- oder 256×256-Tiling (Overlap-Blend) wegen Swin-Attention-RAM | [GitHub](https://github.com/cszn/SCUNet), [arXiv:2203.13278](https://arxiv.org/abs/2203.13278) |
| *Referenz: NAFNet* | *Denoising (SIDD SOTA)* | *17M–60M+ Param. / 115–450 MB* | *MIT-Code, aber Megvii-Weights-Restriktion!* | *40,30 dB PSNR (SIDD); nur nutzbar, wenn eigene Gewichte auf freien Daten trainiert werden* | [GitHub](https://github.com/megvii-research/NAFNet), [arXiv:2204.04676](https://arxiv.org/abs/2204.04676) |
| **Depth Anything V2 Small** | **Monokulare Tiefenkarte** für realistischen Lens Blur / Bokeh (518×518) | **24,8M Param.** / **~94,6 MB** (FP32; ~25–48 MB INT8/FP16) | **Apache 2.0** *(nur `Small`!)* | Echtzeit- bis Sub-Sekunden-Inferenz auf Snapdragon-Flaggschiffen (QNN/GPU); extrem scharfe Objektkanten ohne Tiefensensor | [GitHub](https://github.com/DepthAnything/Depth-Anything-V2), [arXiv:2406.09414](https://arxiv.org/abs/2406.09414), [Qualcomm AI Hub](https://aihub.qualcomm.com/models/depth_anything_v2) |

#### D. Semantische Galerie-Suche & Lokale Gesichtserkennung (Modul 1.1)

| Modell | Aufgabe | Parameter & Größe | Lizenz (verifiziert) | Smartphone-Geschwindigkeit / Benchmark | Quelle |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **YuNet + SFace** (`opencv_zoo`) | Lokale Gesichtserkennung + 128D-Embedding-Clustering (Alben nach Personen) | YuNet: **~76K Param. (~0,4–0,7 MB)**; SFace: leichtgewichtiges CNN | **MIT / Apache 2.0** (OpenCV Zoo) | YuNet **~1,6 ms** (Desktop-CPU) / <15 ms auf Mobile-CPU; komplett offline für Personen-Cluster & Auto-Anonymisierung | [OpenCV Zoo](https://github.com/opencv/opencv_zoo) |
| **SigLIP 2 (`ViT-B`)** | Multilinguale Bild-Text-Embeddings für Offline-Galerie-Suche | **86M Param.** (~86 MB INT8 / ~172 MB FP16) | **Apache 2.0** (Code & Gewichte) | Hintergrund-Indizierung via `WorkManager` beim Laden (~50–150 ms/Bild auf Mobile-GPU); Vektor-Suche über 20.000 Fotos in <20 ms | [arXiv:2502.14786](https://arxiv.org/abs/2502.14786), [GitHub](https://github.com/google-research/big_vision) |
| **Qwen3.5-4B (Multimodal VLM)** *(bereits in Ordo!)* | Tiefen-Bildanalyse, Alt-Text, komplexe Fragen, Beleg-/Brief-Strukturierung | **4B Param.** (GGUF Q4_K_M ~2,5 GB + `mmproj`) | **Apache 2.0** | Läuft via `llama.cpp` (`llama-mtmd` / `--mmproj`); nativer 262K-Kontext, Text + Bild + Video-Verständnis | [Hugging Face](https://huggingface.co/Qwen/Qwen3.5-4B), [llama.cpp](https://github.com/ggml-org/llama.cpp) |

#### E. Dokumentenerkennung, Dewarping & OCR (Modul 1.4)

| Modell / Engine | Aufgabe | Parameter & Größe | Lizenz (verifiziert) | Geschwindigkeit / Benchmark | Quelle |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **DocAligner (`LCNet-050` / `FastViT-T8`)** | **4-Eck-Dokumentenerkennung** (Live-Kamera & Galerie) | `LCNet-050`: **1,1M Param. / 4,91 MB**; `FastViT-T8`: **3,3M / 13,17 MB** | **Apache 2.0** | ONNX CPU (Core i9 Ref.): **1,06 ms** (`LCNet-050`) / **12,58 ms** (`FastViT-T8`); auf Android-Kamera-Preview problemlos mit **30–60 FPS** lauffähig | [GitHub](https://github.com/DocsaidLab/DocAligner) |
| **UVDoc** *(ETH Zürich, SIGGRAPH Asia 2023)* | **3D-Dokumenten-Entzerrung (Dewarping)** gewölbter Buchseiten & Falten | **~8M Param.** (kompaktes FCN-Grid) | **MIT** | SOTA auf DocUNet-Benchmark (MS-SSIM & Line Distortion LD) bei Bruchteil der Kosten von Transformer-Modellen (`DocTr`); via ONNX mobil einsetzbar | [GitHub](https://github.com/tanguymagne/UVDoc), [arXiv:2302.02887](https://arxiv.org/abs/2302.02887) |
| **PP-OCRv5 Mobile** *(PaddleOCR 3.0 via RapidOCR / LiteRT)* | **Primäre On-Device-OCR** (Det + Cls + Rec, Druck & Handschrift, multilingual) | Det: **4,6 MB**, Rec: **15,8–16,5 MB** (~5M Param.), Cls: **0,58 MB** → **~21,7 MB gesamt** | **Apache 2.0** (Code & Gewichte) | **80,15 %** gewichtete Gesamtgenauigkeit (vs. **53,01 %** bei PP-OCRv4 Mobile!): gedrucktes Englisch **87,53 %** (v4: 65,98 %), Handschrift Englisch **49,44 %** (v4: 25,50 %); mit FP16 + OpenCL/XNNPACK interaktiv auf Android | [GitHub](https://github.com/PaddlePaddle/PaddleOCR), [arXiv:2507.05595](https://arxiv.org/abs/2507.05595), [RapidOCR](https://github.com/RapidAI/RapidOCR) |
| **Tesseract 5 (`Tesseract4Android`)** | **Fallback-OCR** für >100 Nischensprachen & saubere Fließtext-Bücher | Engine + **4–23 MB** pro `.traineddata`-Sprache (`tessdata_fast`) | **Apache 2.0** | Mehrere 100 ms bis wenige Sekunden pro DIN-A4-Seite (OpenMP Multi-Thread); schwach bei unruhigen Fotos, stark bei sauberen Dokumenten | [Tesseract](https://github.com/tesseract-ocr/tesseract), [Tesseract4Android](https://github.com/adaptech-cz/Tesseract4Android) |

---

## (d) Phasenplan (Umsetzungs-Roadmap für Kotlin + Android Views)

**Architektur-Grundregel für kleine APK-Größe:** Das Ordo-Basis-APK enthält nur leichte Core-Bibliotheken (`Coil`, `SubsamplingScaleImageView`, `CameraX`, `ZXing-C++`, `OpenCV`-Subset, `DocAligner LCNet-050` ~5 MB, `MediaPipe Selfie Segmenter` ~0,4 MB). Größere KI-Modelle (`PP-OCRv5` 22 MB, `MI-GAN` 20 MB, `MobileSAM` 20 MB, `UVDoc`, `Depth Anything V2 Small`, `Real-ESRGAN`, `SCUNet`, `SigLIP 2`) werden als **modulare On-Demand-Pakete mit SHA-256-Verifikation** über den Ordo-Modellmanager (wie schon bei `Qwen3.5-4B`) heruntergeladen.

### Phase 0: Gemeinsames Vision- & Inference-Fundament (Wochen 1–3)
- **Deliverables:**
  - Neues Gradle-Modul `:core:vision-runtime`: Einheitliche Kotlin-Abstraktion für **ONNX Runtime Mobile** (CPU/NNAPI), **ncnn** (Vulkan Compute) und **LiteRT** (GPU/XNNPACK) mit Memory-Guard (`ActivityManager.MemoryInfo`), Kachel-Scheduler (Tiled Inference) und Thermal-Monitoring (`PowerManager.addThermalStatusListener`, [Android Docs](https://developer.android.com/reference/android/os/PowerManager)).
  - Gemeinsamer **On-Demand-Modellmanager** (Download, Resume, SHA-256-Check, Speicherbereinigung, Geräte-Tier-Empfehlung).
  - NDK-Build-Pipeline (CMake) für `OpenCV 5.1`, `ZXing-C++`, `LibRaw`, `Exiv2`, `libultrahdr` (`arm64-v8a` primär, `armeabi-v7a` optional).

### Phase 1: Ordo Scanner MVP — „Microsoft-Lens-Ersatz“ (Wochen 4–8)
- **Deliverables:**
  - **Kamera-Scanner-View (CameraX + Views):** Echtzeit-Dokumentenerkennung via `DocAligner LCNet-050` (~30 FPS), Stabilitäts-Auto-Capture, manuelle 4-Eck-Lupe, Mehrfach-Scan-Warteschlange.
  - **Bildoptimierungs-Pipeline (OpenCV):** Perspektiv-Warp, Dokument-Filter (*Original*, *Magic Color*, *Dokument S/W*, *Whiteboard-Entspiegelung*).
  - **QR-/Barcode-Universal-Scanner (`ZXing-C++`):** Zero-Copy YUV-Analyse, Parser für SEPA-EPC-QR, WLAN, vCard, URLs mit Sicherheits-Preview.
  - **Offline-OCR & Export:** Integration von `PP-OCRv5` Mobile (via ONNX Runtime / RapidOCR) + `PDFBox-Android` für **unlimitierte durchsuchbare PDF/A-Dateien**, direkt speicherbar in Ordo Dateien oder **Ordo Vault**.
- **Meilenstein:** Schlägt Adobe Scan Free (keine 25-Seiten-Grenze, keine Cloud) und ersetzt Microsoft Lens funktional.

### Phase 2: Ordo Bilder MVP — Galerie & Pro-Non-Destructive-Editor (Wochen 9–14)
- **Deliverables:**
  - **Hochleistungs-Galerie (Views + RecyclerView + Coil 3):** MediaStore-Beobachtung, Timeline-Scrubber, Ordner/Alben, verschlüsselte **Vault-Alben** (Direct-Stream-Decoder), `SubsamplingScaleImageView` für verlustfreien Zoom, Video-Wiedergabe nahtlos über Ordos bestehendes **Media3**.
  - **GPU-Editing-Engine (OpenGL ES 3.0 `RGBA16F` + AGSL ab API 33):** Nicht-destruktiver Node-Graph (JSON/XMP-Sidecar), Echtzeit-Regler (Belichtung, Kontrast, Lichter/Tiefen, Weißabgleich, HSL, RGB-Kurven, Schärfen, Korn, Zuschnitt/Perspektive), **`.cube`-3D-LUT-Import**, Vergleichs-Split-View, Undo/Redo-History.
  - **RAW-, HDR- & Metadaten-Engine:** `LibRaw`-Import (DNG/CR3/NEF/ARW/RAF), `libultrahdr`-Gainmap-Erhalt, `Lensfun`-Korrektur, `Exiv2`-Viewer & 1-Tap-Privacy-Scrubber beim Teilen.
- **Meilenstein:** Auf Augenhöhe mit Snapseed + Basis-Lightroom, aber mit vollwertiger Galerie & Vault.

### Phase 3: On-Device-KI-Studio & Neural-Scanner-Pro (Wochen 15–20)
- **Deliverables (Modul 1.1 Bilder):**
  - **KI-Maskierung:** `MediaPipe Selfie Multiclass` (sofort) + `MobileSAM` (1-Tap-Objektmaske für lokale Belichtung/Farbe/Freistellen).
  - **Magic Eraser:** `MI-GAN` (Instant-Inpainting) + optional `LaMa` (High-Res-Export).
  - **Lens Blur / Bokeh:** `Depth Anything V2 Small` + GPU-Bokeh-Shader.
  - **Upscaling & Denoise:** `Real-ESRGAN` (`realesr-general-x4v3`) via `ncnn-vulkan` + `SCUNet` (gekachelt).
  - **Offline-Suche & Personen:** Hintergrund-Worker (`WorkManager` beim Laden/Idle) für `YuNet`+`SFace` und `SigLIP 2`.
- **Deliverables (Modul 1.4 Scanner):**
  - **3D-Dewarping:** `UVDoc` (ONNX) für Buchseiten & Knitterbelege + automatische Fingerentfernung (`MI-GAN`).
  - **Tesseract-5-Plugin:** Optional ladbare `.traineddata`-Pakete für seltene Sprachen.

### Phase 4: `Qwen3.5-4B`-Multimodal-Intelligenz & Ökosystem-Integration (Wochen 21–24)
- **Deliverables:**
  - **Hybrid-OCR → Strukturierte Daten:** `Qwen3.5-4B` (`llama.cpp` + `mmproj`) extrahiert aus gescannten Rechnungen/Verträgen/Visitenkarten strukturiertes JSON/Markdown, erzeugt automatische Dateinamen/Tags und sendet direkt an **Ordo Notizen (1.3)** & **Ordo PDF-Suite (1.2)**.
  - **„Ask My Gallery“ & Auto-Kuration:** Multimodales Q&A über Fotos, Duplikat-/Unschärfe-Erkennung, automatische Alt-Texte.
  - **Ordo Bridge (1.7 MCP) & Desktop (1.8):** Freigabepflichtige MCP-Tools (`scan_document`, `ocr_file`, `batch_edit_photos`, `search_gallery`, `scrub_exif`), Live-Desktop-Bearbeitung großer RAW-Bibliotheken.

---

## (e) Testansatz (Qualitätssicherung, Benchmarks & Compliance)

### 1. Automatisierte Bild- & Shader-Qualität (Modul 1.1)
- **Golden-Image-Regressionstests:** Fester Korpus aus 30 Referenzbildern (sRGB JPEG, 14-Bit-RAW DNG/ARW/CR3, Ultra-HDR-JPEG mit Gainmap, HEIC, 50-MP-Großbild). Jeder Edit-Graph wird auf Pixel-Äquivalenz gegen Referenz-Outputs geprüft:
  - Deterministische Shader-Edits: **PSNR ≥ 45 dB**, **SSIM ≥ 0,995**, maximaler Farbabweichung **ΔE2000 < 1,0** zwischen GLES3- und AGSL-Pfad.
  - Gainmap-Test: Verifizieren via `libultrahdr`, dass EXIF + HDR-Gainmap nach Export erhalten bleiben.
  - EXIF-Scrubber-Test: Nach „Teilen ohne Metadaten“ müssen GPS, Kamera-Seriennummer, Software-Tags und eingebettete Thumbnails zu **0 %** vorhanden sein (geprüft mit `Exiv2`).

### 2. Wissenschaftliche Qualitäts-Benchmarks für KI- & Scanner-Pipelines (Modul 1.1 & 1.4)
- **OCR-Genauigkeit (Modul 1.4):** Automatisierte Evaluation auf eigenem mehrsprachigen Testset (DE/EN/FR/CJK: Rechnungen, Kassenbons, Buchseiten, Handschrift, schlechtes Licht):
  - Zielwerte (gedruckte Dokumente DE/EN): **CER (Character Error Rate) < 2,0 %**, **WER (Word Error Rate) < 5,0 %** (orientiert an [PP-OCRv5 Benchmarks](https://arxiv.org/abs/2507.05595)).
  - PDF-Textlayer-Test: Extrahierter Text aus erzeugtem PDF via `PDFBox` muss Position (Bounding-Box-IoU ≥ 0,85) und Lesereihenfolge exakt erhalten.
- **Dokumentenerkennung & Dewarping (Modul 1.4):**
  - Eckenerkennung (`DocAligner`): **IoU ≥ 0,92** auf 200 Real-World-Fotos (verschiedene Untergründe: weiß auf weiß, Holz, Teppich, starke Schatten).
  - 3D-Entzerrung (`UVDoc`): Quantitative Prüfung über **MS-SSIM** und **Line Distortion (LD)** angelehnt an das [DocUNet/UVDoc-Evaluationsprotokoll](https://arxiv.org/abs/2302.02887) + Messung der OCR-CER *vor vs. nach* Dewarping (Ziel: mind. **30 % CER-Reduktion** bei gewölbten Buchseiten).
- **QR/Barcode-Stresstest (`ZXing-C++`):** Test-Suite über 15 Symbologien (inkl. invertierte Codes, 30° Neigung, leichte Bewegungsunschärfe, beschädigtes ECC-Level Q/H) mit Ziel-Erkennungsrate **>98 %** und Latenz **<20 ms/Frame**.
- **Inpainting / Denoise / SR (Modul 1.1):** Automatisierte Stichproben mit **LPIPS / PSNR / SSIM** (z. B. SIDD-Subset für `SCUNet`, Mask-Inpainting-Set für `MI-GAN`/`LaMa`) sowie Sichtprüfung auf **Kachel-Artefakte (Seam-Check)** an 256×256-Tile-Grenzen.

### 3. Geräteklassen-, Speicher- & Thermal-Tests (Android Macrobenchmark)
Tests mit **Jetpack Macrobenchmark** ([Android Docs](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview)) auf drei definierten Ziel-Tiers:

| Metrik | Tier 1: Budget (4 GB RAM, Helio/SD 6xx) | Tier 2: Mittelklasse (8 GB RAM, SD 7xx / Tensor) | Tier 3: Flaggschiff (12+ GB RAM, SD 8 Gen 3 / Elite) |
| :--- | :--- | :--- | :--- |
| Galerie-Scroll-Jank (10.000 Fotos) | <1 % Dropped Frames (60 Hz) | <0,5 % (90/120 Hz) | <0,2 % (120 Hz) |
| Live-Dokumentenerkennung (`DocAligner`) | ≥15 FPS (<65 ms) | ≥30 FPS (<33 ms) | 60 FPS (<16 ms) |
| QR-Scan (`ZXing-C++`) | <25 ms/Frame | <12 ms/Frame | <6 ms/Frame |
| Magic Eraser (`MI-GAN` 512×512) | <300 ms (CPU/GPU) | <80 ms (GPU/NNAPI) | <15 ms (GPU/NPU) |
| OCR pro DIN-A4-Seite (`PP-OCRv5` Mobile) | <2,5 s | <1,0 s | <0,4 s |
| Peak-RAM-Budget (ohne `Qwen3.5-4B`) | **<350 MB** (kein OOM/LMK-Kill) | **<550 MB** | **<800 MB** |

- **Thermal- & Batch-Stresstest:** 50-Seiten-Scan mit OCR + 20-Fotos-Batch-Export (RAW → JPEG) im Dauerlauf; Verifikation, dass `ThermalStatus.SEVERE` automatisch Tiling/Thread-Count drosselt und kein Absturz oder Datenverlust entsteht.

### 4. Privacy-, Sicherheits- & Lizenz-Compliance-Tests (CI/CD-Gates)
- **Zero-Network-Audit:** Instrumentation-Test im Flugmodus + mit lokalem Proxy/Firewall-Monitor (`iptables`/VPN-Sinkhole): Weder Modul 1.1 noch Modul 1.4 dürfen (außer explizit vom Nutzer gestarteten Modell-Downloads) ein einziges Byte Netzwerkverkehr erzeugen.
- **Vault-Forensik-Test:** Nach Bearbeitung eines verschlüsselten Fotos oder Scans im Ordo Vault prüfen, dass in `/cache`, `MediaStore`, Thumbnail-Datenbanken und Clipboard **keine unverschlüsselten Artefakte** zurückbleiben.
- **Automatisierter GPL-3.0- & F-Droid-Check in GitHub Actions:**
  - Gradle-Lizenz-Plugin + SBOM-Check blockiert jeden PR, der Non-Commercial-, CC-BY-NC- oder GMS/Play-Services-Abhängigkeiten (`com.google.android.gms:*`, `play-services-mlkit-*`) in den FOSS-Flavor einführt.
  - Verifikation aller Modell-Download-Manifeste (Lizenz-Tag, Upstream-URL, SHA-256-Hash) vor jedem Release.
