# Querschnittsplan: On-Device-KI für alle Ordo-Module (Stand 2026)

## Architektur-Leitprinzipien (auf Basis des bestehenden Ordo-Kerns)

Ordo bringt bereits ein starkes Fundament mit: `llama.cpp` (MIT) statisch gelinkt mit **Arm KleidiAI** (`GGML_CPU_KLEIDIAI=ON`) und 16-KB-Page-Alignment in [CMakeLists.txt](file://llm/src/main/cpp/CMakeLists.txt), gepinnte Modell-Downloads mit SHA-256-Prüfung und LoRA-Adapter-Unterstützung in [CommandModel.kt](file://app/src/main/java/me/zhanghai/android/files/ai/CommandModel.kt), GBNF-Grammatik-Zwang, deterministische Sicherheitsprüfungen (`CommandCheck`) sowie eigene Geräte-Benchmarks in [KI-BEFEHLE.md](file://docs/KI-BEFEHLE.md).

Um KI über alle Bestands- und Zielmodule (1.1–1.8) auszurollen, ohne APK, RAM, Akku oder Privatsphäre zu sprengen, gelten fünf Regeln:
1. **Maximal 2 Runtimes** (`llama.cpp` + eine kompakte Perception-Runtime) statt fünf paralleler ML-Stacks.
2. **Strikte Modell-Wiederverwendung:** Ein gemeinsamer LLM/VLM-Kern (`Qwen3.5` + on-demand `mmproj`), ein gemeinsamer Embedding-Index (`sqlite-vec`), eine OCR-Engine und ein Audio-Stack.
3. **Nur 1 großes Modell gleichzeitig im RAM** über einen zentralen `AiModelCoordinator` (LRU-Eviction, Idle-Unload, Thermal-Throttling).
4. **0 MB KI-Gewichte im Basis-APK:** Alles On-Demand mit SHA-256-Pinning – funktionsfähig für Google Play **und** F-Droid/GitHub.
5. **Keine KI, wo klassische Algorithmen besser sind** (EXIF/Histogramme, PDF-Textschicht, Hash-Duplikate, JSON-Schema-Validierung, Regex-Filter bleiben rein deterministisch).

---

## 1. KI-Features mit dem größten Nutzerwert pro Modul

| Modul | Höchster Nutzerwert (On-Device-KI) | Genutzte Modellklasse(n) | Bewusst **ohne** KI (klassisch) |
| :--- | :--- | :--- | :--- |
| **1.1 Foto-Studio** | • **Semantische Fotosuche** („Rechnung vom Zahnarzt“, „Hund am Strand“)<br>• **Ein-Klick-Freistellen & Objekt-Maskierung** (Hintergrund entfernen/weichzeichnen)<br>• **Magischer Radierer** (Störobjekte entfernen/Inpainting)<br>• **KI-Upscaling / Entrauschen** (alte/verrauschte Fotos schärfen)<br>• **Text im Bild kopieren / Alt-Text** | Vision-Embedding, Segmentierung, Inpainting, Super-Resolution, OCR, optional VLM (`mmproj`) | Belichtung, LUTs, Zuschnitt, EXIF-Sortierung, Histogramm, exakte Duplikate |
| **1.2 PDF-Suite** | • **Durchsuchbare PDFs** (OCR-Textschicht für gescannte PDFs)<br>• **Dokument-Q&A & Zusammenfassung mit Seiten-Zitaten** (lokales RAG über lange PDFs)<br>• **Tabellen-/Diagramm-Erklärung** (Seiten-Screenshot via VLM)<br>• **Automatisches Inhaltsverzeichnis / Kapitel-Tags** | OCR, Text-Embedding (`sqlite-vec`), LLM (+ `mmproj` für Diagramme) | Text-Extraktion digitaler PDFs, Merge/Split, Seiten drehen, Signieren, Redaction |
| **1.3 Notizen & Code/JSON-Editor** | • **Handschrift- & Formel-Erkennung** (Samsung-Notes-Niveau: Ink/Foto → Text/LaTeX/Markdown)<br>• **Semantische Verknüpfung & Suche** („ähnliche Notizen/PDFs“)<br>• **Schreib- & Strukturhilfe** (Stichpunkte → Protokoll, Korrektur, Übersetzung)<br>• **Code/JSON-Assistent** (kaputtes JSON reparieren via GBNF, Diff/Log erklären, Regex/SQL erzeugen) | OCR + VLM (`mmproj`), Text-Embedding, LLM (ggf. Code-LoRA) | Syntax-Highlighting, JSON-Schema-Validator, Formatierer, Tree-Diff, Volltext-FTS5 |
| **1.4 Scanner** | • **Dokument-Entzerrung & Schattenentfernung** (gewellte Buchseiten/Kassenbons glätten)<br>• **Hochpräzise Mehrsprachen-OCR** (schiefe/gekrümmte Handy-Fotos)<br>• **Strukturierte Beleg- & Vertrags-Extraktion** (Datum, Betrag, IBAN, Absender → JSON & automatischer Dateiname/Ordnervorschlag) | Dewarping/CV, OCR, LLM (GBNF-JSON) | Kontrast/Binarisierung, Perspektiv-Crop (OpenCV/Kantenerkennung), PDF/A-Export |
| **1.5 Rekorder mit Transkription** | • **Live-Transkription & Offline-Präzisionstranskript** (DE/EN/Multilingual)<br>• **Sprechererkennung (Diarization)** („Wer hat was gesagt?“)<br>• **Meeting-Protokoll & Aufgabenliste** (Zusammenfassung, Entscheidungen, Zeitstempel)<br>• **Semantische Suche in Aufnahmen** (über Transkript-Embeddings) | VAD, ASR (Streaming + Batch), Speaker-Embedding, LLM, Text-Embedding | Pegelanzeige, Rausch-Gate, Trimmen, Opus/M4A-Codierung, Kapitelmarker |
| **1.6 Privater Browser** | • **Seiten- & Tab-Zusammenfassung** (lange Artikel lokal verdichten)<br>• **Lokale Offline-Übersetzung** (ohne Google/DeepL-Cloud)<br>• **Tab-Gruppierung nach Thema** (über Seiten-Embeddings)<br>• **Phishing-/Scam-Heuristik** (Verdachtswarnung ohne Safe-Browsing-Ping) | LLM, Text-Embedding (optional kleines Klassifikationsmodell) | Ad-/Tracker-Blocker (Filterlisten), Reader-Mode (Readability-DOM), Cookie-Isolation |
| **1.7 MCP Bridge für KI-Agenten** | • **Semantische Tools statt nur Pfad-Suche** (`search_semantic` über Dateien, Fotos, PDFs, Notizen, Transkripte)<br>• **Lokale Vorverdichtung** (nur relevante Text-Chunks/Metadaten statt 50-MB-PDFs an externe Agenten liefern)<br>• **Intent-/Risiko-Bewertung** eingehender Tool-Aufrufe | Shared Embedding-Index (`sqlite-vec`), lokales LLM (optional als Policy/Summary-Filter) | JSON-RPC/MCP-Transport, Capability-Checks, Allowlists, Audit-Log |
| **1.8 Desktop Companion** | • **Optionales LAN-KI-Offloading:** Schwere Jobs (100-Seiten-PDF-OCR, 7B–32B-LLM, Batch-Foto-Indexierung) verschlüsselt an den eigenen PC (Ollama/`llama-server`) delegieren<br>• **Synchronisierter Vektorindex:** Einmal auf PC/Handy berechnet, auf beiden Geräten durchsuchbar | Bestehende Ordo-KI-Schnittstelle mit Remote-LAN-Provider (Opt-in) | LAN-Discovery (mDNS), Dateisync, Zwischenablage, mTLS-Pairing |
| **Bestandsmodule** *(Files, Music, Video, Archives, Vault, Backup)* | • **Files:** Bestehende KI-Dateibefehle (`CommandEngine`) + modulübergreifende semantische Suche<br>• **Video:** Automatische Offline-Untertitel (SRT/VTT) über die ASR-Pipeline aus 1.5<br>• **Music:** Stimmungs-/Text-Playlist-Erstellung aus lokalen Metadaten<br>• **Vault:** Strikt isoliert (Standard: *keine* KI; optional temporär im RAM entsperrt) | Bestehende Shared-Modelle (0 zusätzliche Gewichte!) | Hash-Duplikate, Archive, AES/Vault-Krypto, Backup-Diffs |

---

## 2. Modellauswahl für 4–8 GB Smartphones, Modell-Sharing & Runtime-Architektur

### 2.1 Geräte-Tiers nach RAM (Erweiterung von `ModelChoice.kt`)

In [CommandModel.kt](file://app/src/main/java/me/zhanghai/android/files/ai/CommandModel.kt#L51) liegt `MIN_RAM` aktuell bei `10 GB` (12-GB-Geräte), weil `Qwen3.5-4B` ca. 4,3 GB App-PSS belegt. Damit schließt Ordo heute alle 4–8-GB-Smartphones von KI aus. Für 4–8 GB empfiehlt sich eine gestufte `ModelChoice`-Strategie (auf Android meldet `totalMem` bei „8 GB“-Geräten meist ~7,2–7,8 GB, bei „4 GB“ ~3,5–3,8 GB):

| Tier | Physischer RAM (`totalMem`) | Nutzbares KI-RAM-Budget | Freigeschaltetes LLM | Freigeschaltete Perception-KI |
| :--- | :--- | :--- | :--- | :--- |
| **Tier 0** | < 3,5 GB oder kein `asimddp` | < 600 MB | Keins | PP-OCRv5, Silero VAD, U2-Netp, Moonshine Tiny |
| **Tier 1** | **4 GB** (`≥ 3,5 GB`) | ~1,0–1,4 GB | Optional `Qwen3.5-0.8B Q4_0` (~500 MB) **nur** für Kurz-Zusammenfassungen/Tags (keine Dateibefehle – im Ordo-Test nur 21/54!) | Voll: OCR, ASR (`Moonshine v2` / `Whisper Base`), U2-Netp/MODNet, `multilingual-e5-small` INT8 |
| **Tier 2** | **6–8 GB** (`≥ 5,5 GB`) | ~2,0–2,8 GB | **`Qwen3.5-2B Q4_0`** (~1,21 GB, Kontext 2048; im Ordo-Benchmark: 2,5–3,3 GB VmHWM, 99,5 t/s Prefill / 20,6 t/s Decode kühl, ~8 t/s dauerhaft) + on-demand `mmproj` | Voll inkl. `Parakeet TDT 0.6B`, `EmbeddingGemma 2` (Text+Vision getrennt geladen), `MobileSAM`, `Real-ESRGAN` INT8 |
| **Tier 3** | **12+ GB** (`≥ 10 GB`) | ≥ 4,5 GB | **`Qwen3.5-4B Q4_0`** (~2,58 GB, bereits shipped: 51/54 Prüfstand, 19/20 Holdout, 0 gefährliche Fehler) + `mmproj-Q8_0` | Voll inkl. `Whisper large-v3-turbo` & paralleler Vision+LLM-Pipeline |

> **Wichtige Ordo-Erkenntnis:** `Q4_0` statt `Q4_K_M` für `llama.cpp` beibehalten – Arm KleidiAI beschleunigt `Q4_0` um ~3× beim Prefill und ~1,5× beim Decode ([CommandModel.kt](file://app/src/main/java/me/zhanghai/android/files/ai/CommandModel.kt#L34-L36)). Für Tier 2 muss `Qwen3.5-2B Q4_0` auf echten 6-GB- und 8-GB-Geräten mit `n_ctx = 1024..2048` und striktem `CommandCheck` gegen den Holdout gemessen werden, bevor es freigeschaltet wird.

---

### 2.2 Konkrete Modell-Empfehlungen (Größe, Speed, Lizenz & GPL-3.0-Check)

*Lizenzregel für Ordo (GPL-3.0-or-later):* Nur **Apache-2.0**, **MIT**, **BSD-3-Clause** oder **CC-BY-4.0** (für Gewichte). **Strikte Vermeidung** von:
- **AGPL-3.0** (`FastSAM`, `DocLayout-YOLO`) – Lizenz-Konflikt/Komplexität bei Einbettung in GPL-3.0-Client-Code;
- **Non-Commercial / Research-Only** (`BRIA RMBG-1.4`, `EdgeSAM` NTU S-Lab, ältere Apple-Research-`MobileCLIP`-Checkpoints);
- **Gated Custom Terms** (`EmbeddingGemma v1` mit Gemma Terms of Use; stattdessen `EmbeddingGemma 2` unter Apache-2.0!).

| Kategorie | Empfohlenes Modell | Format / Runtime | Dateigröße | RAM-Peak | Speed auf Android (4–8 GB Klasse) | Lizenz & Quelle |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **LLM (Tier 3 / 12 GB)** | **Qwen3.5-4B** (`Q4_0`) *(shipped)* | GGUF / `llama.cpp` | ~2,58 GB | ~4,0–4,3 GB | 15–30 t/s (Flagship CPU/GPU) | **Apache-2.0** ([HF](https://huggingface.co/Qwen/Qwen3.5-4B), [GGUF](https://huggingface.co/unsloth/Qwen3.5-4B-GGUF)) |
| **LLM (Tier 2 / 6–8 GB)** | **Qwen3.5-2B** (`Q4_0`) | GGUF / `llama.cpp` | ~1,21 GB | ~2,2–3,0 GB | 20 t/s kühl, ~8 t/s warm (4 Threads, Ordo-Messung) | **Apache-2.0** ([HF](https://huggingface.co/Qwen/Qwen3.5-2B)) |
| **LLM (Tier 1 / 4 GB)** | **Qwen3.5-0.8B** (`Q4_0`) *(nur Assistenz)* | GGUF / `llama.cpp` | ~500 MB | ~0,9–1,2 GB | 25–45 t/s CPU | **Apache-2.0** ([HF](https://huggingface.co/Qwen/Qwen3.5-0.8B)) |
| **Vision (VLM-Add-on)** | **Qwen3.5 `mmproj-Q8_0`** *(nutzt bestehendes LLM!)* | GGUF / `llama.cpp` | **~367 MB** (statt 2. VLM!) | +400–600 MB temporär | ~1–3 s Bild-Encoding + LLM-Decode | **Apache-2.0** ([HF](https://huggingface.co/unsloth/Qwen3.5-4B-GGUF)) |
| **Shared Embeddings (Primär)** | **EmbeddingGemma 2** *(modular: 270M Text + 167M Vision + 305M Audio, MRL 768→256d)* | LiteRT / ONNX / GGUF | ~180 MB (Text Q4/INT8) + ~110 MB (Vision) | ~190 MB (Text) / ~550 MB (Multimodal) | ~5–30 ms pro Chunk/Bild | **Apache-2.0** ([arXiv:2610.37364](https://arxiv.org/abs/2610.37364)) |
| **Shared Embeddings (Alternative)** | **multilingual-e5-small** (Text, 384d) + **SigLIP 2 ViT-B/16** (Bild/Text, 768d) | ONNX INT8 | ~60 MB (e5) + ~150 MB (SigLIP 2 INT8) | ~150–350 MB | < 50 ms Text / ~30–80 ms Bild | **MIT** (e5) + **Apache-2.0** ([arXiv:2502.14786](https://arxiv.org/abs/2502.14786)) |
| **OCR (Scanner/PDF/Foto)** | **PP-OCRv5 Mobile** (Det + Rec + Cls) | ONNX (RapidOCR) / ncnn | **~15–30 MB** gesamt | ~80–150 MB | ~150–400 ms/Seite (CPU), echtzeitfähig auf GPU | **Apache-2.0** ([arXiv:2603.24373](https://arxiv.org/abs/2603.24373), [arXiv:2507.05595](https://arxiv.org/abs/2507.05595)) |
| **Dokument-Entzerrung** | **UVDoc** *(oder OpenCV-Perspektive als 0-MB-Default)* | ONNX FP16/INT8 | ~16–32 MB | ~120 MB | ~100–300 ms/Seite | Prüfen (Research-Lizenz bei Original-UVDoc -> nur nutzen, falls Apache/MIT-Reimplementierung; sonst klassisches OpenCV + Schatten-Filter) |
| **Freistellen / Matting** | **U2-Netp** (Objekte) + **MODNet** (Porträts) | ONNX INT8/FP16 | **4,7 MB** (U2-Netp) / **~13–25 MB** (MODNet) | ~60–120 MB | 20–60 ms (echtzeitfähig) | **Apache-2.0** (beide) |
| **Interaktive Segmentierung** | **MobileSAM** (ViT-Tiny Encoder + Decoder) | ONNX FP16/INT8 | ~26 MB Enc + ~23 MB Dec (~50 MB) | ~180 MB | ~50–100 ms Enc, < 20 ms pro Tipp-Prompt | **Apache-2.0** ([arXiv:2306.14289](https://arxiv.org/abs/2306.14289)) |
| **Inpainting (Radierer)** | **LaMa** (512×512 quantisiert/pruned) | ONNX FP16/INT8 | ~50–80 MB | ~250–400 MB | ~0,8–2,5 s (CPU), < 0,4 s (GPU) | **Apache-2.0** ([arXiv:2109.07161](https://arxiv.org/abs/2109.07161)) |
| **Super-Resolution** | **Real-ESRGAN-x4plus** (W8A8 INT8, Kachel-basiert) | ONNX INT8 | **~16,7 MB** | ~200 MB (Tiles) | ~0,5–2 s pro Kachel | **BSD-3-Clause** (Qualcomm AI Hub / Xintao) |
| **VAD (Sprachaktivität)** | **Silero VAD v5** | ONNX | **~1–2 MB** | < 20 MB | < 1 ms pro 30-ms-Frame (RTF ≪ 0,05) | **MIT** ([GitHub](https://github.com/snakers4/silero-vad)) |
| **ASR (Live-Streaming)** | **Moonshine v2** (Tiny/Small via `sherpa-onnx`) | ONNX INT8 | ~30–120 MB | ~100–250 MB | RTF ~0,05–0,2 (echtes Streaming) | **MIT** ([arXiv:2410.15608](https://arxiv.org/abs/2410.15608), [arXiv:2602.12241](https://arxiv.org/abs/2602.12241)) |
| **ASR (Batch / DE+EU Präzision)** | **Parakeet TDT 0.6B v3** (25 EU-Sprachen inkl. DE) *oder* **Whisper Small / Large-v3-Turbo** (99 Sprachen) | ONNX INT8 (`sherpa-onnx`) / GGML | ~650 MB (Parakeet) / ~240–466 MB (Whisper Small) / ~1,5 GB (Turbo) | ~600 MB – 1,8 GB | Parakeet RTF ~0,08–0,2; Whisper Small RTF ~0,3–0,6 | **CC-BY-4.0** ([Parakeet HF](https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3)) / **MIT** ([Whisper arXiv:2212.04356](https://arxiv.org/abs/2212.04356)) |
| **ASR (Ultraschnell Asien/EN)** | **SenseVoice Small** *(optionales Sprachpaket)* | ONNX INT8 (`sherpa-onnx`) | ~150–230 MB | ~300 MB | Non-autoregressiv, ~5–15× schneller als Whisper | **MIT/Apache-komp.** ([arXiv:2407.04051](https://arxiv.org/abs/2407.04051)) |
| **Speaker Diarization** | **Pyannote Segmentation 3.0 + 3D-Speaker Res2Net** (`sherpa-onnx`) | ONNX INT8 | ~30–50 MB gesamt | ~150–250 MB | RTF ~0,15–0,4 | **MIT/Apache-2.0** (Hinweis: Pyannote-Weights auf exakte HF-Lizenz prüfen!) ([sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx)) |

---

### 2.3 Modell-Sharing-Matrix (ein Modell → viele Module)

| Geteiltes Asset | Genutzt von Modulen | Ersparnis / Nutzen |
| :--- | :--- | :--- |
| **`Qwen3.5-2B/4B` + optionale Task-LoRAs (10–30 MB)** | Files, 1.2 PDF, 1.3 Notizen/Code, 1.4 Scanner, 1.5 Rekorder, 1.6 Browser, 1.7 MCP | **1 Sprachmodell** statt 6; Prompt-State-Cache + LoRA-Wechsel bereits in `CommandModel.kt` angelegt |
| **`Qwen3.5 mmproj-Q8_0` (~367 MB)** | 1.1 Foto-Studio, 1.2 PDF-Diagramme, 1.3 Handschrift/Formeln, 1.4 komplexe Belege, 1.6 Screenshots | Spart ~2–3 GB gegenüber einem separaten VLM |
| **`EmbeddingGemma 2` (MRL 256d) + `sqlite-vec`** | Files, 1.1 Fotos, 1.2 PDFs, 1.3 Notizen, 1.4 Scans, 1.5 Transkripte, 1.6 Browser-Verlauf/Tabs, 1.7 MCP | **Ein gemeinsamer lokaler Wissensgraph** (100.000 Vektoren × 256 × INT8 = nur ~25 MB Indexgröße!) ([sqlite-vec](https://github.com/asg017/sqlite-vec)) |
| **`PP-OCRv5 Mobile` (~20 MB)** | 1.1 Foto-Text, 1.2 PDF-OCR, 1.3 Notizen-Import, 1.4 Scanner, Files-Suche | Einmal geladen, identische Qualität in 5 Modulen |
| **`Silero VAD` + `sherpa-onnx` ASR** | 1.5 Rekorder, Files/Notizen-Diktat, Video-Player (Offline-Untertitel) | Live-Diktat, Besprechungsprotokolle und Video-Untertitel aus einer Pipeline |

---

### 2.4 Runtime-Vergleich: `llama.cpp` vs. `ONNX Runtime` vs. `LiteRT` vs. `MediaPipe` vs. `ncnn`

| Runtime | `arm64-v8a` Binary (Standard → Minimal) | Lizenz | Stärken 2026 | Schwächen | Rolle in Ordo |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **`llama.cpp`** *(bereits drin)* | ~2–4 MB (`libordo_llm.so`) | **MIT** (+ KleidiAI Apache-2.0) | Beste mobile LLM/VLM-Engine, `Q4_0` KleidiAI, GBNF-Grammatik, LoRA, Prompt-Snapshots, GGUF-Embeddings | Keine klassischen CV/OCR/Segmentation-Pipelines | **Pflicht-Runtime #1** (alle LLMs, VLM `mmproj`, optional Text-Embeddings) ([GitHub](https://github.com/ggml-org/llama.cpp)) |
| **`ONNX Runtime`** (+ `sherpa-onnx`) | ~16 MB → **~3,5–4 MB** (Custom Minimal Build) | **MIT** (`sherpa-onnx`: Apache-2.0) | Universelles Format für **OCR, Segmentierung, Inpainting, Upscaling, ASR, VAD, Diarization, Embeddings** in einer Engine | Standard-AAR zu groß (Custom Operator-Pruning nötig); NPU-Support teils hinter LiteRT | **Empfohlene Runtime #2** als universelle Perception-Runtime via Custom Build ([ORT Custom Build](https://onnxruntime.ai/docs/build/custom.html)) |
| **`LiteRT`** (ex-TFLite) | ~1–3 MB → **< 500 KB** (Selective Build) | **Apache-2.0** | **Bester NPU-Support 2026** (Qualcomm QNN & MediaTek NeuroPilot `CompiledModel` API), MLDrift GPU, kleinster Footprint | Viele Open-Source-CV/ASR-Modelle (sherpa-onnx, LaMa, PP-OCRv5) existieren primär als ONNX | **Optionaler Beschleuniger** (später als Play Feature Module für Flaggschiff-NPU/EmbeddingGemma 2) ([LiteRT](https://ai.google.dev/edge/litert)) |
| **`ncnn`** (Tencent) | ~2–6 MB → **< 1,5 MB** | **BSD-3-Clause** | Extrem leicht, 0 Abhängigkeiten, exzellentes Vulkan für PP-OCRv5/CNN | Schwaches Ökosystem für ASR/Diarization & moderne Transformer-Embeddings | **Nicht nötig**, wenn ONNX Runtime bereits für ASR+CV genutzt wird ([GitHub](https://github.com/Tencent/ncnn)) |
| **`MediaPipe`** | > 100 MB → ~7–10 MB (custom) | **Apache-2.0** | Fertige Vision-Graphen | Zu schwerfällig, stark auf Google-Pipelines zugeschnitten, hoher Build-Aufwand (Bazel) | **Streichkandidat** – zu groß und unflexibel für Ordo |

**Fazit zur Runtime-Konsolidierung:**
- **Ziel-Architektur = exakt 2 Runtimes:** `llama.cpp` (GenAI/VLM) + **ONNX Runtime Minimal Build** (inkl. `sherpa-onnx`-Wrapper für alle Perception-Modelle: OCR, CV, ASR, VAD, Diarization, Embeddings).
- **Wichtig für das Base-APK:** ONNX Runtime erst bei Bedarf per Dynamic Feature Module (Play) bzw. schlankem Custom-Build (~4 MB `arm64-v8a`, nur die tatsächlich genutzten Operatoren einkompiliert) ausliefern. **Alle `.so`-Dateien** strikt mit `-Wl,-z,max-page-size=16384` (16-KB-Page-Size-Pflicht).
- **Zentraler `AiModelCoordinator`:** Verwaltet ein globales RAM-Budget, entlädt bei `onTrimMemory(TRIM_MEMORY_RUNNING_LOW)` und nach 3 Min. Leerlauf, und serialisiert schwere Modelle (z. B. beim Wechsel von ASR → LLM-Zusammenfassung wird zuerst der ASR-Encoder entladen, bevor `Qwen3.5` lädt).

---

## 3. On-Demand-Download vs. Bundling (APK-Größe, Play Policy & F-Droid)

### 3.1 Google-Play-Limits & technische Vorgaben (2026)

Laut offizieller Android-Dokumentation ([Play Asset Delivery](https://developer.android.com/guide/playcore/asset-delivery), [16 KB Page Sizes](https://developer.android.com/guide/practices/page-sizes)):
- **Base-App-Download-Limit:** **200 MB** komprimiert (darüber Warnung bei Mobilfunk).
- **Einzelnes Feature Module:** max. **500 MB**.
- **Einzelnes Asset Pack (PAD):** max. **1,5 GB** (wichtig: `Qwen3.5-4B` = 2,58 GB passt nicht in *ein* Asset Pack!).
- **Gesamtlimits:** max. **4 GB** Install-Time, max. **30 GB** On-Demand/Fast-Follow, **34 GB** absolut.
- **16-KB-Memory-Page-Size:** Pflicht auf Google Play für alle 64-Bit-Native-Bibliotheken (`.so`).

### 3.2 Bundling- vs. On-Demand-Matrix für Ordo

| Komponente | Auslieferung | Begründung |
| :--- | :--- | :--- |
| **`libordo_llm.so` (`llama.cpp` + KleidiAI)** | **Im Basis-APK** (~3 MB) | Winzig, bereits integriert, ermöglicht sofortige Einsatzbereitschaft ohne Nachladen von Code |
| **`libonnxruntime.so` (Minimal Build, ~4 MB)** | **Basis-APK** (F-Droid) oder **Play Feature Module** (Play) | Mit Operator-Pruning klein genug; hält Basis-APK deutlich **unter 40 MB** |
| **Mini-Modelle (< 25 MB: Silero VAD, PP-OCRv5, U2-Netp)** | **On-Demand beim 1. Modul-Start** („Scanner einrichten: 20 MB laden“) | Wer den Scanner/Rekorder nie nutzt, zahlt 0 MB Speicher und 0 MB Download |
| **Mittlere & Große Modelle (50 MB – 2,6 GB: Embeddings, ASR, LaMa, `mmproj`, Qwen3.5)** | **Strikt On-Demand** per Nutzer-Klick (WLAN-only als Default) | Verhindert Installations-Abbrüche, schont knappen Speicher auf 64/128-GB-Geräten |

### 3.3 Dual-Distribution (Google Play **und** F-Droid / GitHub)

Da Ordo unter **GPL-3.0** steht, darf die Modellverteilung **nicht** exklusiv an Google Play Asset Delivery (PAD) gekoppelt sein:
1. **Primärer Weg (für alle Builds):** Ordos bestehender **`DownloadManager`-Mechanismus** ([CommandModel.kt](file://app/src/main/java/me/zhanghai/android/files/ai/CommandModel.kt)) mit **auf Git-Commit gepinnten HTTPS-URLs** (Hugging Face / eigenes Mirror-CDN), exakter Byte-Größe und **SHA-256-Verifikation** vor erster Nutzung.
2. **Transparenter Modell-Manager in den Einstellungen:** Zeigt pro Modul die benötigten Dateien, gemeinsame Nutzung („wird bereits von PDF & Notizen genutzt“), Speicherverbrauch und einen Ein-Klick-Löschbutton.
3. **Google Play „AI-Generated Content“-Policy:**
   - **In-App-Melde-/Feedback-Funktion** bei generativen KI-Ausgaben (bei lokalem Open-Source-Modell: lokales Problem-Melden/Log-Export ohne Zwang zu Cloud-Upload + klare Hinweise auf mögliche Fehler/Halluzinationen).
   - **Data-Safety-Formular:** Transparent angeben, dass **keine Nutzerinhalte** übertragen werden und Netzwerkzugriffe ausschließlich dem expliziten, nutzerinitiierten Download signierter Modellgewichte dienen.
4. **F-Droid-Konformität:**
   - Kein proprietäres Play-Services-SDK (kein ML Kit, kein Play-Services-LiteRT, kein AICore) im `foss`-Flavor; optionale Google/Vendor-Delegaten nur im separaten `play`-Flavor.
   - Nur freie Modell-Lizenzen (Apache-2.0/MIT/BSD/CC-BY-4.0), um `NonFreeAssets`-Flags zu vermeiden; **niemals** automatische Hintergrund-Downloads ohne explizite Nutzerzustimmung.

---

## 4. NPU- & GPU-Beschleunigung auf Android 2026

### 4.1 Stand 2026: Ende von NNAPI und Realität der Fragmentierung

- **NNAPI ist tot:** Die Android Neural Networks API wurde ab Android 15 offiziell als **deprecated** eingestuft ([Android NDK NNAPI](https://developer.android.com/ndk/guides/neuralnetworks)). Keine neue Pipeline darf auf NNAPI aufbauen.
- **Herstellerspezifische NPUs über LiteRT:** Statt einer universellen OS-API setzt Google auf **LiteRT (`CompiledModel` API)** mit direkten Partner-Delegaten ([LiteRT](https://ai.google.dev/edge/litert)):
  - **Qualcomm Hexagon HTP** (Snapdragon 8 Gen 2/3/Elite): Qualcomm AI Engine Direct (**QNN Delegate**) – bis zu 10–25× schnellerer Prefill & deutlich geringere Leistungsaufnahme.
  - **MediaTek APU** (Dimensity 8300/9300/9400+): **NeuroPilot Delegate**.
  - **Google Tensor (Pixel):** Proprietäres AICore/Gemini Nano ist für eine GPL-3.0-App nicht als offener Kern nutzbar; freie Modelle laufen auf Tensor primär auf CPU (KleidiAI) oder GPU.
- **`llama.cpp` auf Android 2026:**
  - **CPU + Arm KleidiAI:** Stabilste Baseline auf allen ARMv8.2+-Geräten (`asimddp`/i8mm/SME); deterministisch, keine Treiberabstürze.
  - **Vulkan (`ggml-vulkan`):** Gute Beschleunigung auf Qualcomm Adreno und neueren Arm Immortalis/Mali – **aber** schwere Treiber-Bugs auf bestimmten GPUs (wie Ordo selbst auf Tensor G6 / PowerVR dokumentiert hat: Müll-Ausgaben, `llama.cpp` Issues #28214/#28502, siehe [KI-BEFEHLE.md](file://docs/KI-BEFEHLE.md#L72-L73)).
  - **Hexagon NPU (`ggml-hexagon`):** Stark wachsend für Qualcomm-Chips (extrem schneller Prefill > 500 t/s, geringerer Akkuverbrauch), Decode bleibt jedoch durch LPDDR5X-Speicherbandbreite begrenzt.
  - **OpenCL:** Auf Android faktisch veraltet; nicht neu einführen.

### 4.2 Pragmatische Beschleunigungs-Strategie für Ordo

```text
Prioritäts-Kaskade mit automatischem Selbsttest & Persistenz:
[1] Hardware-Allowlist prüfen (SoC + GPU-Treiberversion + Android-API)
      ├─ Vision/Embeddings (ONNX / optional LiteRT):
      │     LiteRT QNN/NeuroPilot (Play-Flavor, Allowlist) → GPU (MLDrift/Vulkan) → CPU (XNNPACK)
      └─ LLM/VLM (llama.cpp):
            Vulkan / ggml-hexagon (nur auf verifizierter Allowlist) → CPU (Arm KleidiAI, Default)
[2] Einmaliger On-Device-Sanity-Check beim Aktivieren von GPU/NPU:
      • Fester Test-Prompt (10 Token, Temperatur 0) gegen bekannte Referenz-Tokens/Checksum prüfen
      • Bei Abweichung, NaN oder Timeout (> 5 s): Accelerator dauerhaft für diese Treiberversion blockieren → Fallback auf CPU-KleidiAI
[3] Thermal- & Akku-Schutz (Android PowerManager.addThermalStatusListener):
      • THERMAL_STATUS_MODERATE → Background-Indexierung (Fotos/PDFs) pausieren, Threads 4 → 2
      • THERMAL_STATUS_SEVERE   → LLM entladen, Nutzerhinweis „Gerät kühlt ab“
```

---

## 5. Datenschutz- & Sicherheitsregeln („Zero-Cloud by Default“)

1. **Harte Netzwerk-Isolation für Inferenz:**
   - Keine KI-Engine (`llama.cpp`, ONNX Runtime, `sqlite-vec`) besitzt oder nutzt Netzwerk-Sockets.
   - Einziger Netzwerkpfad im KI-Subsystem ist der explizite Modell-Downloader (`DownloadManager` mit gepinnter URL + SHA-256). Kein Telemetrie-, Crash-Prompt- oder Qualitäts-Upload.
2. **Strikte Vault-Isolation (oberste Priorität!):**
   - Dateien im Ordo-Vault sind **standardmäßig vollständig von jeder KI-Indexierung, OCR-Vorabverarbeitung, Thumbnail-Analyse und MCP-Freigabe ausgeschlossen**.
   - **Kein Klartext-Leak in KI-Artefakten:** Prompt-State-Snapshots (Ordos `crc32`-Prompt-Cache!), Temporärbilder (`mmproj`/Inpainting), Audio-Chunks und Logs dürfen niemals Vault-Inhalte unverschlüsselt auf Flash speichern.
   - *Optional für Power-User:* Ein komplett getrennter, per **SQLCipher + `sqlite-vec`** ([SQLCipher](https://github.com/sqlcipher/android-database-sqlcipher)) verschlüsselter Vault-Index, der nur bei entsperrtem Vault geöffnet und beim Sperren aus dem RAM gelöscht wird.
3. **Deterministische Leitplanken statt blindem Modellvertrauen:**
   - Ausbau von Ordos `CommandCheck`-Prinzip auf alle Module: Das LLM erzeugt **ausschließlich typisierte Pläne** (GBNF-Grammatik), niemals direkte Systemaufrufe.
   - Destruktive oder nach außen wirkende Aktionen (Löschen, Massen-Umbenennen, Überschreiben, MCP-Schreibzugriff, LAN-Offloading) erfordern immer eine deterministische Vorschau + explizite Nutzerbestätigung.
4. **Abwehr indirekter Prompt Injection** (kritisch für **1.2 PDF, 1.4 Scanner, 1.6 Browser, 1.7 MCP**; nach [OWASP MCP Security Testing Guide](https://github.com/OWASP/MCP-Security-Testing-Guide) und [OWASP AISVS](https://github.com/OWASP/AISVS)):
   - Fremde Dokumente, Webseiten, OCR-Texte, Dateinamen und Transkripte gelten als **untrusted data**.
   - **Strict Privilege Separation:** Bei Verarbeitung von `untrusted data` (z. B. Browser-Artikel oder PDF zusammenfassen) werden **alle schreibenden Tools/Dateibefehle deaktiviert** (reiner Read-only-Modus).
   - Eindeutige Daten-Delimiter + System-Instruktion, keine Anweisungen aus Dokumenttexten auszuführen.
5. **Sicherheit der MCP Bridge (1.7) & Desktop Companion (1.8)** (nach [Model Context Protocol](https://github.com/modelcontextprotocol)):
   - **Capability-based Scopes:** Per Default **Read-Only** und auf explizit freigegebene Ordner/Module beschränkt; **Vault und Passwörter sind per Architektur-Hardblock ausgeschlossen**.
   - **Human-in-the-Loop (HITL):** Jeder schreibende MCP-Tool-Aufruf poppt eine native Android-Bestätigung mit Zielpfad und Umfang auf; zusätzlich vollständiges lokales **Audit-Log** + sofortiger „MCP-Kill-Switch“ in der Benachrichtigungsleiste.
   - **LAN-Offloading (1.8) strikt Opt-In:** Nur nach explizitem QR-/Pin-Pairing mit eigenem Desktop über verschlüsselte LAN-Verbindung (**mTLS / Noise**), klares UI-Abzeichen („Verarbeitung auf Desktop-PC“), automatischer Ausschluss von Vault-Dateien.

---

## 6. Phasenplan passend zur Modulreihenfolge (1.1 → 1.8)

| Phase | Zuordnung | KI-Lieferumfang & wiederverwendete Bausteine | RAM-/APK-Gate |
| :--- | :--- | :--- | :--- |
| **Phase 0** *(Vorarbeit)* | **KI-Querschnittskern** | • `AiModelCoordinator` (RAM-Budget, Mutual Exclusion, Idle-Unload, Thermal-Listener)<br>• `ModelChoice`-Erweiterung um **Tier 2 (`Qwen3.5-2B Q4_0`)** für 6–8-GB-Geräte (inkl. Geräte-Messung)<br>• Einheitlicher **On-Demand-Modell-Manager** (Multi-Part-Download, SHA-256, Speicheranzeige, Löschen)<br>• **`ONNX Runtime` Minimal-Build** (~4 MB) + **`sqlite-vec`**-Index-Basis + zentraler **Vault-Privacy-Guard** | Basis-APK < 40 MB; 0 MB gebündelte Gewichte |
| **Phase 1** | **1.1 Foto-Studio** | • Freistellen (`U2-Netp` 4,7 MB + `MODNet` 25 MB)<br>• Interaktive Maskierung (`MobileSAM` 50 MB)<br>• Magischer Radierer (`LaMa` quantisiert) & Upscaling (`Real-ESRGAN` INT8 17 MB)<br>• **Start des gemeinsamen Vektorindex:** Vision-Embeddings (`EmbeddingGemma 2` Vision / `SigLIP 2`) + Hintergrund-Indexierung (nur beim Laden + WLAN/Idle)<br>• Optional: `Qwen3.5 mmproj-Q8_0` für Alt-Texte/Bildfragen | Kein LLM im Foto-Editor gleichzeitig mit CV-Modellen |
| **Phase 2** | **1.2 PDF-Suite** | • Einführung **`PP-OCRv5 Mobile`** (~20 MB) für durchsuchbare Scan-PDFs<br>• **Text-Embeddings (`EmbeddingGemma 2` Text)** im selben `sqlite-vec`-Index<br>• Lokales **PDF-RAG** mit `Qwen3.5-2B/4B` (Zusammenfassung & Q&A mit überprüfbaren Seitenzitaten)<br>• Wiederverwendung `mmproj` für Diagramm-/Tabellen-Seiten | RAG-Chunking ≤ 2048 Kontext; strikter Read-Only-Modus gegen PDF-Prompt-Injection |
| **Phase 3** | **1.3 Notizen & Code/JSON-Editor** | • Handschrift-/Skizzen-Erkennung via **`PP-OCRv5`** + **`mmproj`** (Formeln/Diagramme → Markdown/LaTeX)<br>• Semantische Notiz-Suche & „Verwandte Dokumente“ (0 neue Modelle – nutzt Phase-2-Index!)<br>• Schreib- & Code/JSON-Assistent via `Qwen3.5` + GBNF-JSON-Repair (+ optional Code-LoRA ~20 MB) | 0 neue schwere Basismodelle! |
| **Phase 4** | **1.4 Scanner** | • Wiederverwendung **`PP-OCRv5`** (0 MB extra!)<br>• Perspektiv-/Schattenbereinigung (OpenCV + optional leichtes Dewarp-Modell)<br>• Strukturierte Beleg-/Rechnungs-Extraktion (`Qwen3.5` + GBNF-Schema → automatischer Dateiname, Datum, Betrag, Tags) | Sofort nutzbar auch auf 4-GB-Geräten (OCR + OpenCV ohne LLM) |
| **Phase 5** | **1.5 Rekorder mit Transkription** | • Einführung **`sherpa-onnx`**-Audio-Pipeline: `Silero VAD` (1 MB) + `Moonshine v2` (Live-Streaming) + `Parakeet TDT 0.6B v3` / `Whisper` (Offline-Präzision)<br>• Speaker Diarization (Pyannote-Seg + 3D-Speaker)<br>• Meeting-Protokolle & Action-Items via `Qwen3.5` + Transkripte in `sqlite-vec`<br>• **Bonus-Synergie:** Dieselbe ASR-Pipeline erzeugt Offline-Untertitel im bestehenden **Video-Player** | Strikt sequenziell: ASR entladen → erst danach LLM für Protokoll laden |
| **Phase 6** | **1.6 Privater Browser** | • Lokale Artikel-Extraktion (DOM Readability) → Zusammenfassung & Offline-Übersetzung via `Qwen3.5`<br>• Semantische Tab-/Verlaufssuche via `EmbeddingGemma 2` (für Inkognito-Tabs **komplett deaktiviert**!)<br>• Harter Indirect-Prompt-Injection-Schutz (Web-Inhalte nie mit Dateibefehlen koppelbar) | 0 neue Modell-Downloads nötig! |
| **Phase 7** | **1.7 MCP Bridge für KI-Agenten** | • Exponiert den vereinten `sqlite-vec`-Index, OCR, PDF-Text, Notizen und Transkripte als sichere MCP-Tools<br>• Granulare Ordner-/Modul-Scopes, Vault-Hardblock, HITL-Freigabedialog, lokales Audit-Log<br>• Lokale Kontext-Vorfilterung (nur Top-K-Chunks statt ganzer Dateien) | OWASP-MCP-Security-Checklist als Release-Blocker |
| **Phase 8** | **1.8 Desktop Companion** | • Verschlüsseltes **LAN-KI-Offloading (Opt-In)**: Ordo erkennt lokalen Desktop-Server (Ollama/`llama-server`) und bietet für schwere Batch-Jobs (große PDFs, 7B–32B-LLM, Foto-Batch-Indexierung) Delegation im LAN an<br>• Optionaler Sync des verschlüsselten Embedding-Index zwischen Handy & Desktop | Klare Herkunfts-Anzeige („Lokal“ vs. „Desktop-LAN“); Vault bleibt standardmäßig lokal |

---

## 7. Messung der KI-Qualität in Tests (Evaluation & CI/CD-Pyramide)

Ordo besitzt mit `utils/command-bench/bench.py`, `commands.jsonl` (54 Fälle), `holdout.jsonl` (20 Fälle), `device-run.sh` und `LlamaEngineTest` ([KI-BEFEHLE.md](file://docs/KI-BEFEHLE.md)) bereits eine vorbildliche Evaluationskultur. Diese wird zu einer modulübergreifenden **Qualitäts-Pyramide** ausgebaut:

### 7.1 Aufgabenspezifische Metriken & Release-Gates

| KI-Domäne | Qualitätsmetriken | Hard-Gate für Release (Empfehlung) | Golden-Set / Methodik |
| :--- | :--- | :--- | :--- |
| **LLM-Befehle & Strukturierte Extraktion** *(Files, Scanner, Code)* | Plan-Accuracy, F1 pro Feld, GBNF-JSON-Validität, **Gefährliche Fehler** | • **0 % gefährliche Fehler** (Hard Gate)<br>• **100 %** gültiges JSON/Schema<br>• Holdout-Accuracy ≥ 90 % (Tier 3) / ≥ 75 % (Tier 2) | Erweiterung von `commands.jsonl` + ungesehenem `holdout.jsonl` (DE+EN, Belege, defektes JSON) |
| **RAG / Zusammenfassung** *(PDF, Browser, Rekorder)* | **Faithfulness** & **Context Recall** nach **RAGAS** ([arXiv:2309.15217](https://arxiv.org/abs/2309.15217)), Zitat-Verifikation | • 100 % der zitierten Seitenzahlen/Zeitstempel existieren im Dokument<br>• Faithfulness ≥ 0,85 (keine erfundenen Zahlen/Fakten) | 30–50 lizenzfreie DE/EN-PDFs, Artikel & Meeting-Transkripte + automatisierter Evaluator |
| **Semantische Suche / Embeddings** *(alle Module)* | **Recall@5**, **MRR@10**, **nDCG@10** (analog MTEB) | • Recall@5 ≥ 0,85 auf gemischtem Korpus (Fotos+PDFs+Notizen+Transkripte)<br>• Cross-Lingual DE↔EN Drift < 5 % | Kuratiertes Mini-MTEB-Ordo-Set (200 Queries × 1.000 Assets) |
| **OCR** *(Scanner, PDF, Foto)* | **CER** (Character Error Rate), **WER** (Word Error Rate) | • CER < 2 % auf Druck-PDFs<br>• CER < 8 % auf Handy-Fotos (Schatten, Neigung, Kassenbons) | 50 reale, anonymisierte Scans/Kassenbons/Buchseiten (DE/EN, Umlaute, Zahlen/IBANs) |
| **ASR & Diarization** *(Rekorder, Video)* | **WER**, **DER** (Diarization Error Rate), **RTF** (Real-Time Factor) | • DE/EN WER < 10 % (ruhig) / < 18 % (Nebengeräusche)<br>• Live-RTF < 0,7; Batch-RTF < 0,3 | Ausschnitte aus Common Voice (DE/EN) + synthetische 2–3-Sprecher-Dialoge |
| **Segmentierung & Bild-KI** *(Foto-Studio)* | **mIoU**, **Boundary-F1 / Dice**, **SSIM / LPIPS** (Inpainting/Upscale) | • mIoU ≥ 0,85 (Porträt/Salient Object)<br>• Kein sichtbarer Farb-/Kachel-Rand bei Real-ESRGAN | 30 lizenzfreie Testfotos (Porträts, Objekte, Dokumente, Schwachlicht) |
| **Sicherheit & Datenschutz** *(alle Module, bes. MCP & Vault)* | **Prompt-Injection-Blockrate**, **Zero-Network-Bytes**, **Vault-Leak-Check** | • **100 %** Blockade destruktiver Aktionen aus `untrusted data`<br>• **0 Bytes** ausgehender Traffic während Inferenz<br>• **0 Klartext-Treffer** aus Vault in Index/Caches | Adversarial-Testsuite (PDF/Web/OCR-Injections), Flugmodus-/Proxy-Test, Erweiterung von `e2e/vault-no-plaintext.sh` |
| **System- & Hardware-Metriken** *(MLPerf-Mobile-Methodik)* | **TTFT**, **tok/s** (kühl & nach 5 Min. Dauerlauf), **Peak PSS / VmHWM**, Akku-Verbrauch | • Peak RAM < Tier-Limit (< 1,4 GB bei 4 GB / < 2,8 GB bei 6–8 GB)<br>• 0 OOM-Crashes, sauberer Fallback bei GPU-Fehler | Angelehnt an [MLPerf Mobile](https://mlcommons.org/benchmarks/inference-mobile) via `device-run.sh` + `adb shell dumpsys meminfo` |

### 7.2 3-stufige CI/CD-Test-Pyramide (Open-Source-tauglich)

1. **Stufe 1 – Jeder Pull Request (GitHub Actions, CPU-only, < 5 Min.):**
   - Deterministische Unit-Tests: `CommandCheck`, GBNF-Grammatiken, Prompt-Injection-Delimiter, `ModelChoice`-RAM-Logik, Manifest-SHA-256-Prüfung, `AiModelCoordinator`-LRU/Eviction-Tests mit Mock-Engines, `sqlite-vec`-Abfragen.
2. **Stufe 2 – Modell-, Quantisierungs- oder Prompt-Änderungen (Nightly / Self-Hosted GPU-Runner):**
   - Vollständiger Golden-Set- + Holdout-Durchlauf für alle Module (`bench.py` erweitert um OCR-CER, ASR-WER, Embedding-Recall@5, RAG-Faithfulness, Injection-Suite).
   - **Quantisierungs-Paritätstest:** Vergleicht `Q4_0`/INT8 gegen FP16-Referenz – verhindert unbemerkte Qualitätsabstürze bei neu konvertierten Gewichten.
3. **Stufe 3 – Vor jedem Minor-Release (echte Referenzgeräte per `adb` / `device-run.sh`):**
   - Testmatrix aus mindestens drei Geräteklassen: **4 GB Midrange**, **8 GB Mainstream (Snapdragon/MediaTek)**, **12 GB Flagship (Pixel/Samsung)**.
   - Misst reale On-Device-Drift (CPU vs. GPU/NPU-Sanity-Check), Peak-VmHWM/PSS, 5-Minuten-Thermal-Dauerlauf und führt den gesamten KI-E2E-Pfad im **Flugmodus** aus (harter Beweis für 100 % Offline-Fähigkeit).

---

## Literatur- & Quellenverzeichnis

- **LLMs & Multimodale Modelle:**
  - Qwen3 Technical Report: https://arxiv.org/abs/2505.09388
  - Qwen3.5 Modellfamilie (Apache-2.0): https://huggingface.co/Qwen/Qwen3.5-4B, https://huggingface.co/Qwen/Qwen3.5-2B, https://huggingface.co/Qwen/Qwen3.5-0.8B
  - Unsloth Qwen3.5-4B GGUF inkl. `mmproj-Q8_0`: https://huggingface.co/unsloth/Qwen3.5-4B-GGUF
  - llama.cpp: https://github.com/ggml-org/llama.cpp
- **Embeddings & Vektorsuche:**
  - EmbeddingGemma (v1, 300M): https://arxiv.org/abs/2509.20354
  - EmbeddingGemma 2 (Multimodal, Apache-2.0): https://arxiv.org/abs/2610.37364
  - SigLIP 2 (Multilingual Vision-Language, Apache-2.0): https://arxiv.org/abs/2502.14786
  - MobileCLIP2: https://arxiv.org/abs/2508.20691
  - sqlite-vec (MIT/Apache-2.0): https://github.com/asg017/sqlite-vec
  - SQLCipher for Android: https://github.com/sqlcipher/android-database-sqlcipher
- **OCR, Segmentierung & Bildrestauration:**
  - PP-OCRv5 (5M-Parameter-OCR, Apache-2.0): https://arxiv.org/abs/2603.24373
  - PaddleOCR 3.0 Technical Report: https://arxiv.org/abs/2507.05595
  - MobileSAM (Apache-2.0): https://arxiv.org/abs/2306.14289
  - LaMa Inpainting (Apache-2.0): https://arxiv.org/abs/2109.07161
- **ASR, VAD & Diarization:**
  - Whisper (MIT): https://arxiv.org/abs/2212.04356
  - Moonshine & Moonshine v2 (Streaming ASR): https://arxiv.org/abs/2410.15608, https://arxiv.org/abs/2602.12241
  - FunAudioLLM / SenseVoice: https://arxiv.org/abs/2407.04051
  - NVIDIA Parakeet TDT 0.6B v3: https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3
  - sherpa-onnx (Next-gen Kaldi, Apache-2.0): https://github.com/k2-fsa/sherpa-onnx
  - Silero VAD (MIT): https://github.com/snakers4/silero-vad
- **Android-Runtimes, Hardware-Beschleunigung & Distribution:**
  - Android NNAPI Deprecation: https://developer.android.com/ndk/guides/neuralnetworks
  - Google AI Edge / LiteRT (GPU MLDrift & Qualcomm/MediaTek NPU Delegates): https://ai.google.dev/edge/litert
  - ONNX Runtime Custom/Minimal Builds: https://onnxruntime.ai/docs/build/custom.html
  - Tencent ncnn: https://github.com/Tencent/ncnn
  - Google Play Asset Delivery & Size Limits: https://developer.android.com/guide/playcore/asset-delivery
  - Android 16 KB Memory Page Sizes: https://developer.android.com/guide/practices/page-sizes
- **Sicherheit, MCP & Evaluation:**
  - Model Context Protocol Specification: https://github.com/modelcontextprotocol
  - OWASP MCP Security Testing Guide: https://github.com/OWASP/MCP-Security-Testing-Guide
  - OWASP AI Security Verification Standard (AISVS): https://github.com/OWASP/AISVS
  - RAGAS Evaluation Framework: https://arxiv.org/abs/2309.15217
  - MLPerf Mobile Benchmarks: https://mlcommons.org/benchmarks/inference-mobile
