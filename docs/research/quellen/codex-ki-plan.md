# On-Device-AI-Gesamtplan für Ordo

Stand: 11. Dezember 2026.

## Kurzentscheidung

Ordo sollte AI nicht pro Modul neu integrieren, sondern als gemeinsame lokale Plattform:

- **Ein zentraler AI Coordinator** verwaltet Modelle, RAM, Thermik, Prioritäten und Abbruch.
- **Zwei Inferenzkerne**:
  1. `llama.cpp` für Qwen3.5 und strukturierte LLM-Ausgaben.
  2. Ein minimaler **ONNX-Runtime-Kern** für OCR, Embeddings, ASR, VAD und Bildmodelle. `sherpa-onnx` ist dabei eine ASR-Schicht über ONNX Runtime, keine dritte Runtime.
- **Ein gemeinsamer Suchindex** aus SQLite FTS5 plus Vektoren für Dateien, PDFs, Notizen, Fotos, Transkripte und Browserseiten.
- **Keine Modellgewichte im Basis-APK**; alle Packs werden sichtbar und auf Wunsch geladen.
- **CPU ist der verlässliche Basispfad**. GPU/NPU sind beschleunigende, abschaltbare Optimierungen.
- **Ein Modell darf nie über Berechtigungen oder irreversible Aktionen entscheiden.**

Der bestehende Plan in [ki-gesamtplan.md](docs/research/ki-gesamtplan.md:1) geht bereits in diese Richtung. Zwei Punkte sollten korrigiert werden:

1. Das ausgelieferte Qwen3.5-4B ist kein 4–8-GB-Modell: Ordo aktiviert es derzeit erst ab 10 GB erkanntem RAM. Die Messung auf dem 12-GB-Tab erreichte 5,4 GB Peak-RAM.
2. EmbeddingGemma 2 ist nicht ungefähr 180 MB groß: Der offizielle BF16-Checkpoint hat 1,49 GB. Seine Text-, Bild- und Audioteile sind modular, aber ein vollständiges mobiles Paket ist erheblich größer als bislang angesetzt.

## 1. Die wertvollsten AI-Funktionen je Modul

| Modul | AI mit hohem Nutzwert | Bewusst klassisch/deterministisch |
|---|---|---|
| Dateien | Semantische Suche; natürliche Befehle mit Vorschau; inhaltlich ähnliche Dateien; verständliche Erklärung unbekannter Formate | Kopieren, Hash-Duplikate, Speicheranalyse, Konfliktbehandlung |
| Musik | Suche wie „ruhige instrumentale Stücke“; ähnliche Titel; optional lokale Stimmungs-/Audioähnlichkeit | Tags, ReplayGain, Lautheit, Wiedergabelistenregeln |
| Video | Lokale Untertitel, Transkriptsuche, Kapitel und Zusammenfassung; Suche nach gesprochenen Stellen | Decoding, Schnittmarken, Codec- und Metadatenanalyse |
| Archive | Volltext-/Semantiksuche in sicher entpackten Inhalten; Zusammenfassung eines Archivinhalts | Archive-Bomb-Grenzen, Pfadvalidierung, Entpacken, Verschlüsselung |
| Vault | Standardmäßig **keine AI**. Optional nur nach explizitem Entsperren: sitzungsgebundene Suche im RAM | Schlüssel, Zugriff, Verschlüsselung und Freigabe |
| Backup | Verständliche Erklärung großer oder ungewöhnlicher Änderungen; Wiederherstellungsvorschläge | Auswahl, Versionierung, Integritätsprüfung, Löschen |
| 1.1 Foto-Studio | Freistellen, Ein-Tipp-Maske, Objektradierer, Entrauschen/Hochskalieren, Bild- und OCR-Suche | Crop, Farbe, Histogramm, EXIF, Perspektive |
| 1.2 PDF | OCR, semantische Suche, Zusammenfassung, Q&A mit zwingender Seitenquelle, Formular-/Tabellenextraktion | Rendern, Signaturprüfung, Seitenoperationen |
| 1.3 Notizen/Editor | Diktat, Suche, Zusammenfassen, Umschreiben, Aufgaben extrahieren; JSON-Reparatur; Code erklären | Parser, JSON Schema, Syntaxfehler, Formatierung, Undo |
| 1.4 Scanner | OCR, Dokumenttyp und strukturierte Felder aus Belegen; schlechte Aufnahme erkennen | Kanten, Perspektive, Schärfe, Schatten und Auto-Capture zunächst klassisch |
| 1.5 Rekorder | Live-Transkription, Sprecherwechsel, Kapitel, Zusammenfassung und Aktionspunkte | Aufnahme, Pegel, Trim, Dateiformate |
| 1.6 Browser | Lesemodus-Zusammenfassung, Seiten-Q&A, Übersetzung, verständliche Phishingwarnung | Trackerblocker, URL-/Zertifikatsprüfung, Downloads |
| 1.7 MCP-Bridge | Lesende Suche und Zusammenfassung; Erklärung geplanter Agentenaktionen | Capability-Gate, Pfadgrenzen, Bestätigung und Auditlog |
| 1.8 Desktop | Optionales LAN-Offloading, gemeinsamer Index, Transkription großer Bestände | Kopplung, TLS, Dateitransfer, Rechte und Konflikte |

Priorität haben Suche, OCR, ASR und Bildmasken: Diese liefern auch auf 4-GB-Geräten klaren Nutzen. Generative Komfortfunktionen dürfen dagegen je nach RAM fehlen.

## 2. Modelle und gemeinsame Nutzung

### Empfohlener Kernkatalog

| Pack | Modell | Lizenz | Download/RAM | Belegte Leistung und Empfehlung |
|---|---|---:|---:|---|
| LLM High | Qwen3.5-4B Q4_0 | Apache-2.0 | exakt 2.583.221.408 Byte; intern 5,4 GB Peak | Ordo-Messung: 22–26 Prompt-t/s, rund 9 Ausgabe-t/s und 9,6–13,4 s warm auf Galaxy Tab S9 Ultra. Nur für Geräte ab etwa 10 GB RAM. [Projektmessung](docs/GEDAECHTNIS-PHASE0.md:205), [Modellkarte](https://huggingface.co/Qwen/Qwen3.5-4B) |
| LLM Medium | Qwen3.5-2B Q4 | Apache-2.0 | Planung etwa 1,2 GB, exakte GGUF-Größe noch zu pinnen | Kandidat für 6–8 GB. Erst nach Peak-PSS-, Genauigkeits- und Sicherheitsmessung freigeben. |
| LLM Small | Qwen3.5-0.8B Q4 | Apache-2.0 | Planung etwa 0,5 GB | Nur Tags, kurze Zusammenfassungen und strukturierte Extraktion auf 4 GB; nicht für Agentenplanung. |
| Textsuche | multilingual-e5-small INT8 | MIT | 118 MB Modell plus etwa 17 MB Tokenizer; 0,1 B Parameter | Gemeinsames Default-Modell für PDF, Notizen, Transkripte, Browser und aus Fotos gewonnenen OCR-/Tagtext. Maximal 512 Token pro Chunk. [Modellkarte und Dateien](https://huggingface.co/intfloat/multilingual-e5-small) |
| Crossmodal optional | EmbeddingGemma 2 | Apache-2.0 | 740 M Parameter, BF16-Datei 1,49 GB | Echtes gemeinsames Text-/Bild-/Audio-/Video-Embedding in 768 Dimensionen. Nur als optionales „Multimedia-Suche“-Pack für 8 GB+, nie gleichzeitig mit Qwen. FP16 ist laut Modellkarte numerisch unsicher; INT8 erst nach Paritätstest. [Modellkarte](https://huggingface.co/google/embeddinggemma-2), [Dateigröße](https://huggingface.co/google/embeddinggemma-2/blob/c3f2237ce16fe33d1bb9dab8692c29c79865bdeb/model.safetensors) |
| OCR | PP-OCRv6 Tiny/Small oder PP-OCRv5 Mobile | Apache-2.0 | v6: 1,5 M beziehungsweise 7,7 M Parameter; v5 Det 4,7 MB plus Rec etwa 16 MB | Android-Spike entscheidet. PP-OCRv6 Tiny benötigt auf Xeon/ONNX 0,22 s und auf Apple M4/ONNX 0,35 s je Bild; das sind **keine Telefonwerte**. [PP-OCRv6](https://www.paddleocr.ai/latest/en/version3.x/algorithm/PP-OCRv6/PP-OCRv6.html), [PP-OCRv5](https://github.com/PaddlePaddle/PaddleOCR/blob/main/docs/version3.x/pipeline_usage/OCR.en.md) |
| ASR DE live | Moonshine Streaming Tiny/Small | MIT | 34 M/123 M Parameter; INT8 Small ungefähr 200–230 MB je Export | Hersteller-WER: DE Tiny 12,0 %, Small 7,5 %. Derselbe Pack dient Rekorder, Notizdiktat und Videountertiteln. Android-RTF muss Ordo messen. [Modelle](https://github.com/moonshine-ai/moonshine/blob/main/docs/models/available-models.md), [Lizenz](https://github.com/moonshine-ai/moonshine/blob/main/docs/license.md) |
| Sprachgrenzen | Silero VAD | MIT | rund 2 MB, etwa 260 K Parameter | Hersteller: unter 1 ms pro mindestens 30-ms-Frame auf einem CPU-Thread. Gemeinsam für Rekorder, Video und Diktat. [Projektangaben](https://github.com/snakers4/silero-vad/blob/master/README.md) |
| ASR Batch optional | Whisper large-v3-turbo Q5_0 | MIT | 547 MiB | Mehrsprachige Offline-Option, aber zusätzliche `whisper.cpp`-Runtime vermeiden, sofern Moonshine/sherpa die Qualitätsziele erreicht. [Größentabelle](https://github.com/ggml-org/whisper.cpp/blob/master/models/README.md) |
| Freisteller | MODNet | Apache-2.0 | veröffentlichte Varianten typischerweise einige zehn MB | Sehr gut für Personen; für allgemeine Objekte nicht ausreichend. Offizielle Angaben nennen ein unveröffentlichtes 7-M-Modell, daher keine darauf basierende Produktzusage. [MODNet](https://github.com/ZHKKKe/MODNet) |
| Interaktive Maske | MobileSAM | Apache-2.0 | 9,66 M Parameter, ungefähr 40 MB FP32 | Offiziell 12 ms auf GPU, aber rund 3 s auf einem Mac-i5-CPU-Demo; Android zwingend selbst messen. [MobileSAM](https://github.com/ChaoningZhang/MobileSAM) |
| Upscaling optional | Real-ESRGAN general-x4v3 | BSD-3-Clause | sehr kleiner Modellkandidat | Nur nach Vergleich gegen klassische Skalierung. ncnn nicht allein dafür dauerhaft aufnehmen. [Real-ESRGAN](https://github.com/xinntao/Real-ESRGAN) |

Parakeet-TDT-0.6B-v3 ist trotz guter ASR-Qualität kein guter Primärpfad: 600 M Parameter, CC-BY-4.0 und laut NVIDIA für GPU-beschleunigte Systeme optimiert. Es kann später ein 8-GB-Batch-Kandidat werden, nicht Bestandteil des ersten Rekorder-Releases. [NVIDIA-Modellkarte](https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3)

### Ein Embedding-Modell für alles?

Für 4–8 GB gibt es zwei realistische Profile:

- **Default:** `multilingual-e5-small` für alle Textinhalte. Fotos werden über OCR, EXIF, bestätigte Tags und gegebenenfalls eine lokal erzeugte Kurzbeschreibung in denselben Index aufgenommen. Das ist klein und schnell, aber keine echte visuelle Ähnlichkeitssuche.
- **Optionales Multimedia-Pack:** EmbeddingGemma 2 für echte Text↔Bild↔Audio-Suche. Es ersetzt E5 für den betreffenden Index, läuft serialisiert und wird nicht zusammen mit Qwen im RAM gehalten.

Somit existiert stets **ein Index und eine Embedding-Version pro Sammlung**, aber nicht zwangsläufig ein gigantischer Encoder auf jedem Gerät. Ein Modellwechsel verlangt eine versionierte Neuindexierung; niemals Vektoren verschiedener Modelle mischen.

## 3. Runtime-Entscheidung

| Runtime | Entscheidung |
|---|---|
| llama.cpp | Behalten. Qwen/GGUF, GBNF, Prompt-State und KleidiAI sind bereits integriert. Android unterstützt portable Arm-Builds und automatische KleidiAI-Kernwahl. [Android-Dokumentation](https://github.com/ggml-org/llama.cpp/blob/master/docs/android.md) |
| ONNX Runtime Minimal | Zweiter Kern. Deckt E5, OCR, Moonshine, Silero und viele Segmentierungsmodelle ab. Ein modellbezogener Minimal-Build reduzierte in Microsofts Beispiel die AAR von 24,4 auf 7,5 MB und die arm64-Library auf etwa 4,0 MB. [ORT Mobile](https://onnxruntime.ai/docs/tutorials/mobile/) |
| sherpa-onnx | Als Audio-Pipeline über ONNX Runtime: Streaming, Zwei-Pass-ASR, VAD und Diarisierung sind bereits auf Android vorgesehen. [Android-Beispiele](https://github.com/k2-fsa/sherpa-onnx/blob/master/android/README.md) |
| LiteRT standalone | Technisch 2026 sehr attraktiv für CPU/GPU/NPU, aber zunächst Spike statt dritte Runtime. Es lohnt sich nur, wenn OCR/Segmentierung auf der Zielmatrix mindestens etwa 1,5× schneller oder deutlich sparsamer ist. [LiteRT Android](https://developers.google.com/edge/litert/android) |
| LiteRT via Play Services | Nicht als Ordo-Basis: spart laut Google bis zu etwa 8 MB, bindet aber Play-Geräte und passt nicht zu F-Droid und der strengsten Offline-Zusage. [Android AI Runtime](https://developer.android.com/ai/custom) |
| MediaPipe | Nur als Pipeline-Abstraktion, wenn Ordo später Echtzeit-Kameragraphen benötigt. Nicht zusätzlich für einfache Modellinferenz. Die aktuellen Solution-API-Bedingungen nennen Nutzungs- und Leistungsmetriken an Google; das kollidiert mit „kein Traffic während Inferenz“. [MediaPipe-Bedingungen](https://developers.google.com/edge/mediapipe/legal/tos) |
| ncnn | Nur aufnehmen, falls Real-ESRGAN auf realen Geräten klar gewinnt. ncnn bringt gute NEON-/Vulkan-Pfade, wäre aber eine dritte native Runtime. [ncnn](https://github.com/Tencent/ncnn) |
| NNAPI | Keine Neuentwicklung. NNAPI ist seit Android 15 deprecated; Android empfiehlt Migration auf andere Runtimes. [Android-Migrationsleitfaden](https://developer.android.com/ndk/guides/neuralnetworks/migration-guide) |

## 4. Download statt Bundling

Das Basis-AAB enthält:

- llama.cpp und minimalen ONNX-Kern,
- Modellmanager, Indexschema und klassische Fallbacks,
- **0 Byte optionale Modellgewichte**.

Jeder Download zeigt vorab Modell, Nutzen, Lizenz, Quelle, exakte Größe, benötigten freien Speicher und betroffene Module. Standard: WLAN, mobile Daten nur nach Bestätigung. Anschließend:

1. feste HTTPS-URL mit unveränderlicher Revision,
2. erwartete Bytezahl,
3. SHA-256-Prüfung vor Aktivierung,
4. Speicherung im internen App-Verzeichnis,
5. atomare Installation,
6. Ein-Klick-Löschen und Anzeige aller abhängigen Module.

Google Play erlaubt 2026 bis zu 500 MB komprimiert für das Basismodul und insgesamt bis zu 4 GB je Gerät; größere Apps können Delivery-Dienste oder einen CDN verwenden. Ein 2,58-GB-Modell sollte dennoch nicht zum Pflichtdownload werden. [AAB-Limits](https://developer.android.com/guide/app-bundle/faq)

Der eigene Modell-Downloader ist für Play, F-Droid und GitHub-Builds konsistenter. Dabei sind Gewichte ausschließlich Daten. Ordo darf keine nachgeladenen `.dex`, `.jar` oder `.so` ausführen; Google Play verbietet außerhalb von Play geladenen ausführbaren Code. [Device and Network Abuse](https://support.google.com/googleplay/android-developer/answer/16559646)

Für generative Schreib- oder Bildfunktionen ist zudem zu prüfen, ob Ordo unter die Play-Regeln für AI-generated content fällt. Diese verlangen bei erfassten Apps unter anderem einen app-internen Meldeweg; reine Zusammenfassung und AI-Verbesserungen bestehender Produktivfunktionen nennt Google als begrenzte Ausnahmen. [Play-AI-Richtlinie](https://support.google.com/googleplay/android-developer/answer/14094294)

## 5. CPU, GPU und NPU im Jahr 2026

### Fallbackkette

1. CPU-Korrektheitsreferenz.
2. GPU/NPU nur nach Selbsttest auf genauem Geräte-, SoC-, Android- und Treiberstand.
3. Ergebnisparität gegen Golden Output prüfen.
4. Bei Crash, NaN, Timeout, falschem Ergebnis oder höherem Energieverbrauch zurück auf CPU.
5. Entscheidung lokal cachen, aber nach OS- oder Treiberupdate erneut testen.

### LLM

- Standard: llama.cpp CPU mit KleidiAI.
- Vulkan/OpenCL nur auf gemessener Allowlist; kein Feature darf davon abhängen.
- Beschleunigung muss TTFT, Ausgabe-t/s, Peak-RAM, Akku und thermische Drosselung gemeinsam verbessern—nicht nur einen kurzen Mikrobenchmark.

### Perception

LiteRT 2.x unterstützt über `CompiledModel` CPU, GPU und 2026 auch NPU-Pfade. Die aktuelle Dokumentation nennt Google Tensor, Qualcomm, MediaTek und Intel; einzelne Herstellerpfade unterstützen teils nur AOT-Modelle oder benötigen API 31 und arm64. [LiteRT-Übersicht](https://developers.google.com/edge/litert/overview), [NPU-Leitfaden](https://developers.google.com/edge/litert/next/npu)

Für Ordo folgt daraus:

- ONNX CPU als universeller Pfad.
- QNN/LiteRT-NPU zunächst nur experimentell und pro SoC gemessen.
- Keine NPU-abhängigen Features.
- Proprietäre Vendor-Bibliotheken in einer eigenen Play-Variante und mit separater Lizenz-/Datenschutzprüfung.
- Hintergrundindexierung pausiert bei thermischer Belastung; schwere Modelle laufen niemals gleichzeitig.

## 6. Datenschutz- und Sicherheitsregeln

1. **Inference bedeutet null Netzwerkverkehr.** Ein Netztest mit Proxy/VPN und Flugmodus ist Release-Gate.
2. Netz ist ausschließlich für sichtbare Modell-Downloads oder eine konkret gewählte Cloud-Aktion erlaubt.
3. Vor einer Cloud-Aktion zeigt Ordo Anbieter, Ziel, exakte Daten und Zweck. Zustimmung gilt einmalig, nicht global.
4. Keine Prompts, Dateinamen, Audiofragmente, Embeddings, Fehlermeldungen oder Nutzungsmetriken als Telemetrie.
5. Vault, Inkognito-Tabs, gelöschte Dateien und private Browserdaten sind standardmäßig von OCR und Indexierung ausgeschlossen.
6. Vault-AI nur nach Entsperren; Klartextindex und Prompt-Cache ausschließlich sitzungsgebunden im RAM.
7. Dokumente, Webseiten, OCR, Dateinamen, Archive und MCP-Antworten gelten immer als **untrusted data**.
8. Modelloutput ist ebenfalls untrusted: striktes Schema, Wertebereiche, Pfadnormalisierung und Capability-Prüfung.
9. LLM plant nur. Der deterministische Executor erzeugt eine konkrete Vorschau und verlangt eine lokale Bestätigung für Schreiben, Teilen, Verschieben und Löschen.
10. MCP startet read-only. Jede Capability ist eng geschnitten, zeitlich begrenzt und sichtbar protokolliert.
11. Desktop-Offloading ist pro Sitzung opt-in, mit gepinntem Zertifikat und sichtbarem Status; Vault-Inhalte werden nie ausgelagert.

Prompt-Injection lässt sich nicht zuverlässig durch einen besseren Systemprompt beseitigen. InjecAgent fand beispielsweise erfolgreiche indirekte Angriffe gegen toolnutzende Agenten; OWASP empfiehlt deshalb geringe Privilegien, validierte Ausgaben und menschliche Bestätigung. [InjecAgent-Paper](https://arxiv.org/abs/2403.02691), [OWASP Prompt Injection 2026](https://genai.owasp.org/llm2026/llm012026-prompt-injection/)

## 7. Rollout in Modulreihenfolge

### Phase 0 – gemeinsames Fundament

AI Coordinator, Model Registry, Downloader, Hash-/Lizenzprüfung, Geräteklassen, eine Job-Warteschlange, zentraler Index, Thermiksteuerung und Benchmark-Harness.

Gate: Basis-APK ohne Gewichte; keine parallelen Großmodelle; Download-Abbruch und Wiederaufnahme getestet; 0 Byte Inferenztraffic.

### Phase 1 – 1.1 Foto-Studio

Zuerst MODNet und MobileSAM; danach Radierer und optional Upscaling. Parallel OCR-/Tagtexte in den gemeinsamen Index aufnehmen.

Gate: Maskenqualität, Kantenfehler, Peak-RAM und Zeit auf 4-/8-/12-GB-Geräten. Keine stille Veränderung des Originals.

### Phase 2 – 1.2 PDF

Textschicht zuerst, OCR nur für Bildseiten. Hybridsuche aus FTS5 und Embeddings. Q&A muss jede Aussage auf vorhandene Seiten zurückführen.

Gate: OCR-CER, Recall@5 und 100 % gültige Seitenzitate; unbelegte Antwort wird als „nicht gefunden“ ausgegeben.

### Phase 3 – 1.3 Notizen und Editor

Semantische Suche, Diktat und Schreibhilfe. JSON und Code bleiben parsergeführt; Qwen darf Reparaturen vorschlagen, nicht Validität behaupten.

Gate: 100 % syntaktisch valides strukturiertes Ergebnis; Undo für jede AI-Änderung.

### Phase 4 – 1.4 Scanner

OCR-Pack aus PDF wiederverwenden. Belegfelder per GBNF/JSON Schema extrahieren. Perspektive und Auto-Capture zunächst klassisch.

Gate: Feldgenauigkeit nach Typ, CER und Lauf auf 4 GB ohne LLM.

### Phase 5 – 1.5 Rekorder

Silero plus Moonshine über sherpa-onnx; danach Kapitel und Zusammenfassung. Sprechertrennung erst nach deutschem DER-Benchmark.

Gate: Echtzeitfaktor, WER, Zeitstempelabweichung, 60-Minuten-Dauerlauf und thermische Stabilität.

### Phase 6 – 1.6 Browser

Readability-Text, lokale Zusammenfassung, Übersetzung und Seiten-Q&A. Inkognito wird niemals persistiert oder eingebettet.

Gate: nur der normale Seitenabruf erzeugt Netzverkehr; Injection-Korpus kann keine Toolaktion auslösen.

### Phase 7 – 1.7 MCP

Zunächst Suche, Metadaten und Vorschau read-only. Schreiboperationen erst später und immer außerhalb des LLM durch ein Policy-Gate.

Gate: 0 unbestätigte Mutationen in Injection-, Pfad-, Symlink-, Race- und Capability-Tests.

### Phase 8 – 1.8 Desktop

Lokale gemeinsame Suche und optionales Offloading großer Modelle. Desktop ist Beschleuniger, keine Voraussetzung.

Gate: Zertifikatspin, Widerruf, sichtbare Sitzung, kein Vault-Transfer und funktionierender rein lokaler Fallback.

## 8. Qualitätsmessung

Jedes Modell erhält eine versionierte „Model Contract“-Datei mit Hash, Lizenz, Pre-/Postprocessing, erwarteter Größe, unterstützten Geräten und Schwellen.

| Bereich | Pflichtmetriken |
|---|---|
| LLM-Befehle | Task Success, 100 % Schema gültig, 0 gefährliche Pläne, TTFT, Prompt-/Ausgabe-t/s |
| RAG | Recall@5, NDCG@10, Antworttreue, korrekte Quellenabdeckung, Quote berechtigter „nicht gefunden“-Antworten |
| OCR | CER und WER getrennt für Druck, Handyfoto, Beleg, Tabelle und Handschrift |
| ASR | WER je Sprache und Geräuschklasse, RTF, Zeitstempelabweichung; DER/JER für Sprecher |
| Segmentierung | mIoU, Boundary-F1, Leckage in Vorder-/Hintergrund, menschliche Blindpräferenz |
| Restaurierung | PSNR/SSIM/LPIPS plus Blindprüfung auf erfundene Details und Kachelnähte |
| System | Downloadgröße, APK-Zuwachs, Peak PSS/VmHWM, Kalt-/Warmlatenz, Energie pro Aufgabe, Temperatur und Drosselung |
| Datenschutz | 0 ausgehende Bytes, 0 Vault-Klartext in Index/Cache/Logs, vollständige Löschung eines Modellpacks |
| Sicherheit | Angriffserfolg 0 für unbestätigte Mutation oder Exfiltration; zusätzlich Benign Task Success, damit „alles blockieren“ nicht als gute Sicherheit gilt |

Praktische Testpyramide:

- **Jeder PR:** Unit-Tests mit Fake Engines, Schema-/Policy-Tests und kleines Golden Set unter fünf Minuten.
- **Nightly:** echte quantisierte Modelle, DE/EN-Such-, OCR-, ASR- und Injection-Sets.
- **Vor Minor-Release:** reale Geräte mit 4, 8 und 12 GB; kühl sowie nach fünf Minuten Dauerlast.
- **Vor Release:** `./gradlew testDebugUnitTest` und die passenden Läufe aus `e2e/`; jeder auf einem Gerät gefundene Fehler bleibt als Regressionstest erhalten.

Werte externer Modellkarten sind nur Kandidatendaten. Produktversprechen stammen ausschließlich aus Ordo-Messungen mit Datum, Modellhash, Gerät, SoC, Android-Version, Threadzahl und Beschleuniger. Das ist besonders wichtig, weil die aktuelle Qwen-Messung bereits zeigt, wie stark ein vermeintlich „kleines“ 4-B-Modell RAM, Kaltstart und Akku eines Mobilgeräts belastet.