# Technische Recherche & Architektur-Konzept: Ordo 1.5 (Recorder) & 1.6 (Private Browser)

**Kontext:** [Ordo](https://github.com/BEKO2210/ordo) ist eine quelloffene Android-All-in-One-App unter **GPL-3.0** (Kotlin, Android Views, lokale KI via `llama.cpp` mit `Qwen3.5-4B`, Media3 + FFmpeg, verschlüsselter Vault, Dateien, Backup; werbe- und trackingfrei) ([GitHub BEKO2210/ordo](https://github.com/BEKO2210/ordo)). Ziel für die Module **1.5 Recorder** und **1.6 Private Browser** ist es, das Niveau der jeweils besten Spezial-Apps zu erreichen, lokale KI dort einzusetzen, wo sie einen messbaren Mehrwert liefert, und strikte **GPL-3.0-Lizenzkompatibilität** sicherzustellen ([GNU License List](https://www.gnu.org/licenses/license-list.html)).

---

## (a) Marktanalyse: Was die Referenz-Apps bieten

### 1. Audio-Recorder & Transkriptions-Apps

#### Samsung Voice Recorder (mit Galaxy AI)
* **Aufnahmemodi:** Standard-Modus (omnidirektional) sowie **Interview-Modus**, der gezielt das obere und untere Mikrofon des Smartphones nutzt, um zwei gegenüberliegende Sprecher räumlich zu trennen und Umgebungsgeräusche zu dämpfen ([Samsung Galaxy AI](https://www.samsung.com/de/galaxy-ai/)).
* **Transcript Assist (ab One UI 6.1):** Automatische Post-Recording-Transkription mit Sprecherzuordnung (Diarisierung), Stichpunkt-Zusammenfassungen und Übersetzung ([Samsung Galaxy AI](https://www.samsung.com/de/galaxy-ai/)).
* **Ökosystem & Grenzen:** Direkter Export in Samsung Notes; Sprachpakete müssen heruntergeladen werden, die KI-Funktionen sind jedoch an Samsung-Hardware, Samsung-Account und teils Cloud-Verarbeitung gebunden ([Samsung Galaxy AI](https://www.samsung.com/de/galaxy-ai/)).

#### Google Recorder (Pixel-exklusiv)
* **100 % On-Device-Echtzeit-Transkription & Audio-Event-Tagging:** Wandelt Sprache live und offline in durchsuchbaren Text um und markiert automatisch Nicht-Sprach-Ereignisse wie *Musik, Lachen, Applaus, Pfeifen* in der Zeitleiste ([Google Recorder](https://recorder.google.com/)).
* **Sprecher-Labels (On-Device-Diarisierung):** Nutzt Googles *Turn-to-Diarize*-Architektur (Transformer-Transducer zur Sprecherwechsel-Erkennung + Embedding-Clustering) für lokale Labels (*Sprecher 1, Sprecher 2*), die bearbeitbar, durchsuchbar und exportierbar sind; lokale Stimmmodelle werden nach Verarbeitung verworfen ([arXiv:2109.11641](https://arxiv.org/abs/2109.11641), [Google Recorder](https://recorder.google.com/)).
* **Auto Clear Voice & KI-Zusammenfassungen:** KI-basierte Sprachisolation zur Unterdrückung von Hintergrundlärm (schaltet dabei Stereo/externe Mikrofone ab) sowie automatische Stichpunkt-Zusammenfassungen (u. a. über Gemini Nano on-device auf neueren Pixel-Modellen) und Wear-OS-Kacheln ([Google Recorder](https://recorder.google.com/)).
* **Grenzen:** Strikt proprietär und exklusiv auf Google-Pixel-Geräte beschränkt ([Google Recorder](https://recorder.google.com/)).

#### Otter.ai
* **Meeting-Assistent:** Echtzeit-Transkription für Präsenz- und Online-Meetings (automatischer **OtterPilot**-Bot für Zoom, Microsoft Teams, Google Meet), Sprecher-Identifikation mit Namens-Training, automatische Zusammenfassungen, **Action-Items**-Extraktion, **Otter AI Chat** (Q&A über vergangene Meetings, E-Mail-Entwürfe) und **Custom Vocabulary** für Fachbegriffe ([Otter.ai](https://otter.ai/)).
* **Preismodell & Limits:**
  * *Basic (Free):* 0 $, limitiert auf 300 Min./Monat, **max. 30 Min./Aufnahme**, 3 Audio-/Video-Importe insgesamt ([Otter.ai Pricing](https://otter.ai/pricing)).
  * *Pro:* ~16,99 $/Monat (8,33 $/Monat bei jährlicher Zahlung), 1.200 Min./Monat, max. 90 Min./Aufnahme, 10 Importe/Monat ([Otter.ai Pricing](https://otter.ai/pricing)).
  * *Business:* ~30 $/Nutzer/Monat (19,99 $ jährlich, ab 5 Seats), unbegrenzte Minuten, max. 4 Std./Aufnahme ([Otter.ai Pricing](https://otter.ai/pricing)).
* **Grenzen:** Reiner Cloud-Dienst mit Abo-Zwang; für sensible Daten (Journalismus, Medizin, Recht, Privatleben) datenschutzrechtlich problematisch ([Otter.ai](https://otter.ai/)).

---

### 2. Mobile Privacy- & Power-Browser (Android)

#### Brave (Android)
* **Brave Shields:** Tief integrierter Ad-, Tracker-, Skript- und Third-Party-Cookie-Blocker auf Basis der Rust-Engine `adblock-rust` inkl. Anti-Fingerprinting-Schutz ([Brave Shields](https://brave.com/shields/), [github.com/brave/adblock-rust](https://github.com/brave/adblock-rust)).
* **Brave Leo:** Browser-nativer KI-Assistent zum Zusammenfassen, Übersetzen und Befragen von Webseiten, PDFs und Videos (Cloud-gehostete Open-Source-Modelle wie Llama/Qwen ohne Training auf Nutzerdaten; erweiterte Modelle als Abo) ([Brave Leo](https://brave.com/leo/)).
* **Speedreader, Playlist & VPN:** **Speedreader** transformiert Artikel-DOMs vor dem vollständigen Rendering in eine werbe- und trackerfreie Leseansicht ([Brave Speedreader](https://brave.com/speedreader/)); **Playlist** speichert Web-Audio/-Video für Offline- und Hintergrundwiedergabe ([Brave Playlist](https://brave.com/playlist/)); systemweites **Firewall + VPN** (Guardian) als kostenpflichtiges Add-on ([Brave Firewall + VPN](https://brave.com/firewall-vpn/)).
* **Datenschutz-Ranking:** Zählt auf `PrivacyTests.org` (Android) regelmäßig zu den Spitzenreitern bei State-Partitioning, Tracking- und Fingerprinting-Schutz ([PrivacyTests.org](https://privacytests.org/)).

#### Firefox Focus (Android)
* **Minimalistischer Datenschutz-Browser:** Auf **GeckoView** aufgebaut; ein Tap löscht Verlauf, Cookies und Sitzungsdaten vollständig ([Firefox Focus](https://www.mozilla.org/en-US/firefox/browsers/mobile/focus/), [GeckoView Docs](https://firefox-source-docs.mozilla.org/mobile/android/geckoview/index.html)).
* **Enhanced Tracking Protection (ETP) & Total Cookie Protection (TCP):** Blockiert standardmäßig Tracker und Cryptominer via Disconnect-Listen und war Mozillas erster Android-Browser mit **Total Cookie Protection** (isolierter „Cookie Jar“ pro besuchter Website gegen Cross-Site-Tracking) ([Mozilla Blog TCP](https://blog.mozilla.org/en/products/firefox/firefox-focus-android-total-cookie-protection/), [Firefox Tracking Protection](https://www.mozilla.org/en-US/firefox/features/private-browsing/)).
* **Grenzen:** Kein Tab-Power-Management, keine Lesezeichen-Verwaltung, kein KI-Assistent, eingeschränkte Konfigurierbarkeit für Dauerbetrieb ([Firefox Focus](https://www.mozilla.org/en-US/firefox/browsers/mobile/focus/)).

#### Samsung Internet (Android)
* **Content-Blocker-Ökosystem & Smart Anti-Tracking:** Native API für Drittanbieter-Adblocker (z. B. AdGuard, Adblock Fast) und On-Device *Smart Anti-Tracking*; schneidet in Vergleichen bei Anti-Fingerprinting für einen OEM-Browser überdurchschnittlich gut ab ([Samsung Internet](https://www.samsung.com/de/apps/samsung-internet/), [PrivacyTests.org](https://privacytests.org/)).
* **Secret Mode:** Privater Modus mit biometrischer Sperre (Fingerabdruck/Gesicht) sowie isolierten, versteckten Lesezeichen und Downloads ([Samsung Internet](https://www.samsung.com/de/apps/samsung-internet/)).
* **Komfort & Galaxy AI (Browsing Assist):** Anpassbare Bottom-Toolbar, **Video Assistant** (Pop-out-Player, Gestensteuerung, Casting) sowie **Browsing Assist** (Zusammenfassen, Übersetzen, Highlights vorlesen) – Letzteres setzt jedoch Samsung-Account, Netzverbindung und kompatible Galaxy-Hardware voraus ([Samsung Internet](https://www.samsung.com/de/apps/samsung-internet/), [Samsung Galaxy AI](https://www.samsung.com/de/galaxy-ai/)).

---

## (b) Killer-Features für Ordo 1.5 & 1.6

Der entscheidende Wettbewerbsvorteil von Ordo entsteht aus **drei Säulen**, die keiner der Wettbewerber vereint: (1) **100 % lokale KI ohne Cloud/Abo** (vorhandenes `Qwen3.5-4B` via `llama.cpp` + lokale ASR/Diarisierung), (2) **strikte GPL-3.0-Transparenz ohne Telemetrie** und (3) **native Modul-Synergien** (Vault, Files, Media3/FFmpeg, Notes 1.3, Bridge 1.7, Desktop 1.8) ([GitHub BEKO2210/ordo](https://github.com/BEKO2210/ordo)).

### Modul 1.5 – Ordo Recorder (Killer-Features)
1. **Zweistufige Hybrid-Transkription (Echtzeit + Studio-Genauigkeit, 100 % offline, ohne Minutenlimit):**
   * *Während der Aufnahme:* Echtzeit-Untertitel mit < 100 ms Latenz über **Moonshine v2** (MIT) ([arXiv:2602.12241](https://arxiv.org/abs/2602.12241)).
   * *Nach der Aufnahme (optional im Hintergrund/beim Laden):* Hochpräziser Refinement-Pass mit **Parakeet TDT 0.6B v3** oder **Whisper Large-v3-Turbo (DE)** plus On-Device-Diarisierung (`pyannote-segmentation-3.0` + `3D-Speaker`) für exakte Sprecherzuordnung und Wort-Zeitstempel ([huggingface.co/nvidia/parakeet-tdt-0.6b-v3](https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3), [Sherpa-ONNX Diarization](https://k2-fsa.github.io/sherpa/onnx/speaker-diarization/index.html)).
2. **Lokales Meeting-Protokoll & „Chat mit allen Aufnahmen“ via Qwen3.5-4B:**
   * Automatische Extraktion von Zusammenfassung, **Action Items** (mit Zuständigem), offenen Fragen, Kapitelmarken und **Custom-Vocabulary-Nachkorrektur** (Eigennamen/Fachbegriffe) – lokal via Ordos `llama.cpp`-Stack, ohne Otter-Abo und ohne Cloud-Upload ([GitHub BEKO2210/ordo](https://github.com/BEKO2210/ordo)).
   * Volltext- & semantische Suche über alle Aufnahmen hinweg mit direktem Sprung zur Millisekunde im Media3-Player.
3. **Studio-Audio-Pipeline („Open Clear Voice“) + Dual-Mic-Interview-Modus:**
   * Aufnahme über Googles Low-Latency-Audio-Library **Oboe** (Apache-2.0) wahlweise in verlustfreiem FLAC/WAV oder effizientem Opus (über Ordos FFmpeg/Media3-Stack) ([github.com/google/oboe](https://github.com/google/oboe)).
   * Nicht-destruktive On-Device-Sprachverbesserung via **DeepFilterNet** (MIT/Apache-2.0) oder **RNNoise** (BSD-3-Clause) – Originalspur bleibt erhalten, schaltbar wie Googles *Auto Clear Voice*, aber auch mit externen USB-C-Mikrofonen nutzbar ([github.com/Rikorose/DeepFilterNet](https://github.com/Rikorose/DeepFilterNet), [github.com/xiph/rnnoise](https://github.com/xiph/rnnoise)).
   * Text-basiertes Audio-Schneiden (Satz im Transkript markieren → Audio-Segment via FFmpeg verlustfrei herausschneiden oder Stille automatisch überspringen).
4. **Tiefe Ordo-Ökosystem-Integration:**
   * **Vault-Recording:** Direkte Aufnahme & lokale Transkription *innerhalb* des verschlüsselten Ordo Vaults (keine unverschlüsselten Temp-Dateien auf dem Dateisystem – ideal für Anwälte, Ärzte, Journalisten).
   * **1-Tap zu Ordo Notes (1.3):** Export als strukturiertes Markdown-Protokoll mit klickbaren Audio-Zeitstempeln.
   * **Universal-Media-Transkriptor:** Transkribiert per Kontextmenü auch beliebige Videos, Sprachnachrichten oder Podcasts direkt aus **Ordo Files / Media3** (inkl. SRT/VTT-Untertitel-Export).

### Modul 1.6 – Ordo Private Browser (Killer-Features)
1. **Desktop-Grade Privacy & GPL-sauberes Ad-/Tracker-Blocking ohne Kompromisse:**
   * **GeckoView** als isolierte Engine mit nativer **Total Cookie Protection**, Fingerprinting-Schutz, **DNS-over-HTTPS (DoH)**, WebRTC-IP-Leak-Sperre, Tracking-Parameter-Stripping (`utm_*`, `fbclid`, `gclid`) und nativer **WebExtensions-Unterstützung** (inkl. uBlock Origin) oder nativ eingebettetem **`adblock-rust`** ([GeckoView Docs](https://firefox-source-docs.mozilla.org/mobile/android/geckoview/index.html), [github.com/brave/adblock-rust](https://github.com/brave/adblock-rust)).
2. **100 % lokales „Ordo Page AI“ (Qwen3.5-4B statt Cloud-KI):**
   * Zusammenfassen, Übersetzen, Kernaussagen-/Tabellen-Extraktion und „Frag diese Seite / dieses PDF“ direkt auf dem extrahierten Readability-DOM mittels Ordos lokalem `Qwen3.5-4B` – Funktionsumfang von Brave Leo & Samsung Browsing Assist bei **0 Byte Cloud-Transfer** ([GitHub BEKO2210/ordo](https://github.com/BEKO2210/ordo), [github.com/mozilla/readability](https://github.com/mozilla/readability)).
3. **Vault-Container-Tabs & Biometrie-Isolation:**
   * Inspiriert von Samsung Secret Mode, aber tief mit dem **Ordo Vault** verzahnt: Separate GeckoView-Kontexte, biometrisch gesperrt; alle darin geladenen Dateien, Screenshots und Offline-Seiten landen direkt verschlüsselt im Vault (keine Spuren im Android-Download-Ordner).
4. **Media-Bridge, Reader-Mode & Knowledge-Clipper:**
   * **Ordo Media3/FFmpeg Hand-off:** Web-Videos und Audio-Streams lassen sich per 1-Tap (analog Samsung Video Assistant / Brave Playlist) als PiP, Hintergrund-Audio oder Offline-Clip an Ordos Media-Player übergeben – inkl. sofortiger Transkription durch Modul 1.5!
   * **Reader Mode + Clip-to-Notes:** Ablenkungsfreier Lesemodus (`Readability.js` / `Readability4J`) mit 1-Tap-Speicherung als sauberes Markdown (inkl. lokal gecachter Bilder) in **Ordo Notes (1.3)** oder als PDF in **Ordo PDF (1.2)**.

---

## (c) Technische Tiefenanalyse: Engines, Modelle, Benchmarks & Lizenzen

### Teil 1: Modul 1.5 – On-Device ASR & Diarisierung auf Android

#### Vergleich der ASR-Stacks (Fokus Deutsch, Android ARM64, GPL-3.0)

| Engine / Modell | Version / Basis | Parameter & Größe (Disk) | Deutsch WER (Benchmark) | Geschwindigkeit Android ARM64 (RTF) | Echtzeit-Streaming | Lizenz & GPL-3.0-Kompatibilität |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **whisper.cpp** (`openai/whisper-large-v3-turbo`) | `v1.9.6` ([Releases](https://github.com/ggml-org/whisper.cpp/releases)) | 809M; `Q5_0`: **~547 MB** ([HF](https://huggingface.co/openai/whisper-large-v3-turbo)) | **~4,91–4,93 %** (Open-ASR-Schnitt DE); FLEURS ~2,1–4,5 %; DE-Fine-Tune `primeline/whisper-large-v3-turbo-german`: **3,20 %** Common Voice / **2,07 %** MLS ([HF primeline](https://huggingface.co/primeline/whisper-large-v3-turbo-german)) | **0,30–0,70** auf Flagships (Snapdragon 8 Gen 3 / 8 Elite; schneller mit Vulkan/GPU) ([whisper.cpp](https://github.com/ggml-org/whisper.cpp)) | Nein (30s-Fenster; simuliert via VAD) | Code & Weights: **MIT** → **GPL-3.0-kompatibel** ([GNU](https://www.gnu.org/licenses/license-list.html)) |
| **whisper.cpp** (`whisper-small` / `whisper-base`) | `v1.9.6` ([whisper.cpp](https://github.com/ggml-org/whisper.cpp)) | `small`: 244M (**~180–190 MB** `Q5_0`); `base`: 74M (**~50–57 MB** `Q5_0`) ([arXiv:2212.04356](https://arxiv.org/abs/2212.04356)) | `small`: **~6,9 %** FLEURS DE (deutlich schwächer als Turbo bei Akzenten/Spontansprache) ([arXiv:2212.04356](https://arxiv.org/abs/2212.04356)) | `small`: **0,20–0,40**; `base`: **0,08–0,15** (Mittelklasse/Flagship) | Nein (30s-Fenster) | **MIT** → **GPL-3.0-kompatibel** |
| **sherpa-onnx + NVIDIA Parakeet TDT 0.6B v3** | `sherpa-onnx` ≥ `v1.12.9` ([Releases](https://github.com/k2-fsa/sherpa-onnx/releases)); FastConformer + TDT ([arXiv:2305.05084](https://arxiv.org/abs/2305.05084), [arXiv:2304.06795](https://arxiv.org/abs/2304.06795)) | ~600M; FP32 ~2,4 GB; **INT8**: ~464 MB Archiv / **~640 MB** entpackt ([HF NVIDIA](https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3)) | **5,04 %** FLEURS `de_de` (FP32 offiziell) ([HF NVIDIA](https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3)); **~6,84 %** (INT8 `sherpa-onnx` Community-Eval); 25 EU-Sprachen (`v2` ist nur Englisch!) | **RTF < 1,0** auf modernen ARM64-CPUs; durch TDT-Frame-Skipping deutlich schneller als autoregressives Whisper gleicher Größe ([arXiv:2304.06795](https://arxiv.org/abs/2304.06795)) | Nein (Offline-Transducer; bis 24 Min. am Stück; Live via Silero VAD) | `sherpa-onnx`: **Apache-2.0**; Weights: **CC-BY-4.0** → **GPL-3.0-kompatibel** ([GNU](https://www.gnu.org/licenses/license-list.html)) |
| **Moonshine / Moonshine v2** (Useful Sensors / Moonshine AI) | v1 ([arXiv:2410.15608](https://arxiv.org/abs/2410.15608)), v2 Ergodic Streaming ([arXiv:2602.12241](https://arxiv.org/abs/2602.12241)) | Tiny: **~27–34M**; Small: **~123M**; Medium: **~245M** (RoPE ohne 30s-Zero-Padding) | DE Streaming: Tiny **~12,0 % WER**, Small **~7,5 % WER** ([arXiv:2602.12241](https://arxiv.org/abs/2602.12241)) | **5× weniger Compute** als Whisper `tiny.en`; v2 mit Sliding-Window-Encoder erreicht **< 100 ms TTFT** auf Edge-CPUs ([arXiv:2410.15608](https://arxiv.org/abs/2410.15608), [arXiv:2602.12241](https://arxiv.org/abs/2602.12241)) | **Ja (natives Low-Latency-Streaming in v2)** | **ACHTUNG:** Neue Streaming-Modelle (inkl. DE) & Code sind **MIT** (kompatibel); ältere non-streaming Nicht-EN-Modelle nutzen die *Moonshine Community License* (< 1 Mio. $ Umsatz → **NICHT GPL-3.0-kompatibel**, strikt meiden!) |
| **Vosk** (`alphacep/vosk-api`, Kaldi) | `vosk-model-small-de-0.15` & `vosk-model-de-0.21` ([Vosk Models](https://alphacephei.com/vosk/models)) | `small`: **45 MB** (~300 MB RAM); `large`: **1,9 GB** (mehrere GB RAM) ([Vosk Models](https://alphacephei.com/vosk/models)) | `small`: **13,75 %** Tuda-DE / **30,67 %** Podcast; `0.21`: **9,83 %** Tuda-DE / **12,82 %** Common Voice / **12,42 %** MLS / **24,00 %** Podcast ([Vosk Models](https://alphacephei.com/vosk/models)) | Sehr schnell (RTF < 0,1 für `small` auf CPU), Zero-Latency-Partials ([github.com/alphacep/vosk-api](https://github.com/alphacep/vosk-api)) | **Ja (natives Streaming)** | **Apache-2.0** → **GPL-3.0-kompatibel** ([github.com/alphacep/vosk-api](https://github.com/alphacep/vosk-api)) |

*(Hinweis: RTF = Verarbeitungszeit / Audiodauer; RTF = 0,20 bedeutet 5× schneller als Echtzeit.)*

#### On-Device-Diarisierung & Sprachvorverarbeitung für Android
* **Diarisierungs-Pipeline (`sherpa-onnx`, Apache-2.0):** Modulares 3-Stufen-System für Android (`arm64-v8a`), lauffähig vollständig offline ([Sherpa-ONNX Speaker Diarization](https://k2-fsa.github.io/sherpa/onnx/speaker-diarization/index.html), [Android APKs](https://k2-fsa.github.io/sherpa/onnx/speaker-diarization/android.html)):
  1. **VAD:** **Silero VAD** (~2 MB ONNX, **MIT** – GPL-3.0-kompatibel) filtert Stille vor der ASR/Diarisierung ([github.com/snakers4/silero-vad](https://github.com/snakers4/silero-vad)).
  2. **Sprecher-Segmentierung:** **`pyannote/segmentation-3.0`** (Powerset-Multi-Class-Loss für überlappende Sprache; 1,47M Parameter, ~5,6 MB FP32 bzw. ~5–8 MB INT8; **MIT-Lizenz** – beachten: HF-Repository ist gated für Erst-Download) ([arXiv:2310.13025](https://arxiv.org/abs/2310.13025), [huggingface.co/pyannote/segmentation-3.0](https://huggingface.co/pyannote/segmentation-3.0)).
  3. **Speaker Embeddings + Clustering:** **3D-Speaker** (`ERes2Net` / `CAM++`, **Apache-2.0**, ~8–15 MB INT8) oder **NVIDIA TitaNet-Small** ([arXiv:2110.04410](https://arxiv.org/abs/2110.04410), ~20–25 MB INT8) + schnelles Clustering ([github.com/modelscope/3D-Speaker](https://github.com/modelscope/3D-Speaker), [Sherpa-ONNX](https://k2-fsa.github.io/sherpa/onnx/speaker-diarization/index.html)).
  * **Gesamt-Footprint & Speed:** Komplette INT8-Diarisierungs-Pipeline benötigt **< 35 MB** Speicher und erreicht auf modernen ARM64-SoCs (Snapdragon 8-Serie) eine **RTF von ca. 0,3–0,5** ([Sherpa-ONNX Android](https://k2-fsa.github.io/sherpa/onnx/speaker-diarization/android.html)).
* **Audio-Noise-Suppression („Clear Voice“):** **DeepFilterNet** (dual **MIT / Apache-2.0**) für hochwertige 48-kHz-Sprachverbesserung oder leichtgewichtiges **RNNoise** (**BSD-3-Clause**) für sehr schwache CPUs ([github.com/Rikorose/DeepFilterNet](https://github.com/Rikorose/DeepFilterNet), [github.com/xiph/rnnoise](https://github.com/xiph/rnnoise)).

#### Architekturentscheidung für Ordo 1.5
* **Kein Vosk als Hauptengine:** Mit 24–31 % WER auf Podcasts/Spontansprache liegt Vosk qualitativ weit hinter modernen Transformer-/FastConformer-Modellen ([Vosk Models](https://alphacephei.com/vosk/models)).
* **Empfohlener Dual-Stack (On-Demand-Download pro Profil, damit Basis-APK klein bleibt):**
  1. **Live-Streaming-Profil:** `Silero VAD` (MIT, 2 MB) + **Moonshine v2 Small DE** (MIT, ~123M) für verzögerungsfreie Live-Untertitel (< 100 ms TTFT).
  2. **High-Accuracy- & Batch-Profil:** **sherpa-onnx + `parakeet-tdt-0.6b-v3-int8`** (CC-BY-4.0, ~464 MB Download, 25 EU-Sprachen, sehr hoher Durchsatz) **und/oder `whisper.cpp` v1.9.6** (MIT, `large-v3-turbo-q5_0` ~547 MB bzw. `primeline/whisper-large-v3-turbo-german` für bestes Deutsch-WER und 99+ Sprachen). *Synergie-Bonus:* `whisper.cpp` teilt sich die **`ggml`-Runtime** mit Ordos bereits integriertem `llama.cpp` ([ggml-org/whisper.cpp](https://github.com/ggml-org/whisper.cpp)).
  3. **Diarisierung:** `sherpa-onnx` (`pyannote-segmentation-3.0` + `3D-Speaker CAM++`, < 35 MB).

---

### Teil 2: Modul 1.6 – Browser-Engine, Ad-/Tracker-Blocking & Reader Mode

#### 1. Browser-Engine: Android `WebView` vs. Mozilla `GeckoView`

| Kriterium | Android `WebView` (System-Chromium) | Mozilla `GeckoView` (Gecko / SpiderMonkey) |
| :--- | :--- | :--- |
| **APK-Größenzuwachs** | **< 2 MB** (nutzt OS-WebView) ([Android WebView](https://developer.android.com/reference/android/webkit/WebView)) | **~84–88 MB** pro ABI (`geckoview-arm64-v8a` AAR; Maven `org.mozilla.geckoview`, Versionen 147–163+ in 2026) ([Maven Mozilla](https://maven.mozilla.org/maven2/org/mozilla/geckoview/)) |
| **Lizenz & GPL-3.0** | Proprietäre/System-Bindung an Google-Play-WebView-Updates | **MPL-2.0** → explizit **GPL-3.0-kompatibel** (Abschnitt 3.3 MPL-2.0) ([GNU License List](https://www.gnu.org/licenses/license-list.html)) |
| **Konsistenz & Updates** | Stark fragmentiert je nach OEM, Android-Version & Play-Updates | **100 % konsistent** über alle Android-Versionen (ab API 21+), unabhängig von Google ([GeckoView Docs](https://firefox-source-docs.mozilla.org/mobile/android/geckoview/index.html)) |
| **WebExtensions** | **Nicht unterstützt** (kein uBlock Origin, kein Dark Reader) | **Voll nativ unterstützt** (`.xpi` / eingebettete Extensions) ([GeckoView Docs](https://firefox-source-docs.mozilla.org/mobile/android/geckoview/index.html)) |
| **Privacy- & Netzwerk-Tiefe** | **Schwerwiegende Lücken:** `shouldInterceptRequest` sieht **keine POST-Bodies** ([WebViewClient](https://developer.android.com/reference/android/webkit/WebViewClient)); Service-Worker-Requests umgehen `WebViewClient` (erfordert `ServiceWorkerControllerCompat`) ([ServiceWorkerControllerCompat](https://developer.android.com/reference/androidx/webkit/ServiceWorkerControllerCompat)); **WebRTC-IP-Leaks** nicht per `WebSettings`-Flag deaktivierbar; kein natives Custom-**DoH**-Routing; kein natives State-Partitioning. | **Best-in-Class:** Natives **Total Cookie Protection** (State-Partitioning), granulare Content-Blocking-/Proxy-/DoH-APIs, WebRTC-Kontrolle, Fingerprinting-Schutz, isolierte Kontexte (`GeckoSession`) ([GeckoView Docs](https://firefox-source-docs.mozilla.org/mobile/android/geckoview/index.html)) |
| **Kotlin/Views-Ökosystem** | Standard `android.webkit.WebView` | **Mozilla Android Components** (`browser-engine-gecko`, `browser-state`, `feature-readerview`, `feature-downloads`) – direkt für Android Views/Kotlin entwickelt ([GeckoView Docs](https://firefox-source-docs.mozilla.org/mobile/android/geckoview/index.html)) |

**Strategische Entscheidung für Ordo 1.6:**
Für das Ziel „Niveau von Brave / Firefox Focus“ scheidet reines Android `WebView` als primäre Privacy-Engine wegen fehlendem State-Partitioning, WebRTC-Leak-Risiken, mangelnder DoH-Kontrolle und Google-Abhängigkeit aus. **Empfohlen wird `GeckoView` (MPL-2.0) mit Mozilla Android Components**, ausgeliefert als **ABI-Split-APK (`arm64-v8a`) bzw. optionales Dynamic Feature / Download-Plugin**, damit Nutzer, die den Browser nicht benötigen, die ~85 MB Engine nicht mitladen müssen.

#### 2. Ad-/Tracker-Blocking-Engines & Filterlisten-Lizenzen (GPL-3.0-Audit!)

**Engine-Optionen:**
1. **`brave/adblock-rust`** (`v0.13.x`, **MPL-2.0** → GPL-3.0-kompatibel): Speichersichere Rust-Engine, per JNI in Android einbindbar; bis zu ~69× schneller als ältere C++-Implementierungen; unterstützt vollständige EasyList- und uBlock-Origin-Syntax inkl. Cosmetic-Filtering und Scriptlet-Injection ([github.com/brave/adblock-rust](https://github.com/brave/adblock-rust), [Brave Shields](https://brave.com/shields/)).
2. **uBlock Origin als native GeckoView-WebExtension** (**GPL-3.0**): Bei Einsatz von GeckoView kann uBlock Origin (oder eine schlanke, vorkonfigurierte Ordo-WebExtension) direkt über die Gecko-`webRequest`- und `dns`-API (inkl. **CNAME-Uncloaking** gegen First-Party-Tracker) ausgeführt werden ([github.com/gorhill/uBlock](https://github.com/gorhill/uBlock)).

**KRITISCHES LIZENZ-AUDIT DER FILTERLISTEN (für GPL-3.0 & F-Droid):**

| Filterliste | Inhalt | Lizenz an der Quelle | GPL-3.0-Kompatibilität (Bündelung in Ordo) |
| :--- | :--- | :--- | :--- |
| **EasyList** & **EasyPrivacy** | Standard-Werbe- & Tracker-Blocker | Dual: **GPL-3.0+ / CC-BY-SA 3.0** ([easylist.to](https://easylist.to/)) | **JA (voll kompatibel über GPL-3.0)** |
| **EasyList Germany** | Deutschsprachige Werbe-/Cookie-Filter | Dual: **GPL-3.0+ / CC-BY-SA 3.0** ([github.com/easylist/easylist](https://github.com/easylist/easylist)) | **JA (voll kompatibel)** |
| **uBlock Origin `uAssets`** | Badware, Privacy, Unbreak, Annoyances | **GPL-3.0** ([github.com/uBlockOrigin/uAssets](https://github.com/uBlockOrigin/uAssets)) | **JA (voll kompatibel)** |
| **AdGuard Filters** | Mobile Ads, Tracking Protection, German | **GPL-3.0** ([github.com/AdguardTeam/AdguardFilters](https://github.com/AdguardTeam/AdguardFilters)) | **JA (voll kompatibel)** |
| **HaGeZi DNS Blocklists** | Multi PRO, Tracker, Threat Intelligence | **GPL-3.0** ([github.com/hagezi/dns-blocklists](https://github.com/hagezi/dns-blocklists)) | **JA (voll kompatibel)** |
| **Disconnect Tracking Lists** *(Standard in GeckoView ETP!)* | Standard-Mozilla-ETP-Listen | **CC BY-NC-SA 4.0** (Non-Commercial!) ([github.com/disconnectme/disconnect-tracking-protection](https://github.com/disconnectme/disconnect-tracking-protection)) | **NEIN – INKOMPATIBEL!** Die NC-Klausel verstößt gegen GPL-3.0 und F-Droid/OSI-Richtlinien ([GNU](https://www.gnu.org/licenses/license-list.html)). **Konsequenz:** In GeckoView darf Ordo keine Disconnect-Listen fest einbundeln; Standard-Blocker muss auf GPL-3.0-Listen (`EasyList`/`EasyPrivacy`/`uAssets`/`AdGuard`) umgestellt werden! |
| **Peter Lowe's Ad Servers** | Kompakte Ad/Tracker-Domainliste | Eigene Nutzungsbedingungen (keine Standard-OSI-Lizenz) ([pgl.yoyo.org/adservers](https://pgl.yoyo.org/adservers/)) | **Vorsicht:** Nicht fest in GPL-3.0-APK bundeln; höchstens als optionale Nutzer-Subscription nachladen lassen. |

#### 3. Reader Mode
* **Primär (im aktiven Browser-Tab): `@mozilla/readability` (`Readability.js` v0.6.x, Apache-2.0)** – GPL-3.0-kompatibel ([github.com/mozilla/readability](https://github.com/mozilla/readability), [GNU](https://www.gnu.org/licenses/license-list.html)). Läuft als GeckoView-Content-Script direkt auf dem bereits hydrierten DOM (funktioniert daher auch bei modernen React/Next.js-SPAs) und wird bereits von Mozilla Android Components (`feature-readerview`) genutzt.
* **Sekundär (Headless / Hintergrund / Speedreader-Light): `dankito/Readability4J` (v1.0.8, Apache-2.0)** – reine Kotlin/JVM-Portierung auf Jsoup-Basis ([github.com/dankito/Readability4J](https://github.com/dankito/Readability4J)). Ideal, um geteilte Links ohne Browser-Rendering blitzschnell als sauberen Text für **`Qwen3.5-4B`-Zusammenfassungen** oder **Ordo Notes (1.3)** zu extrahieren.

---

## (d) Phasenplan (Umsetzung für Ordo 1.5 & 1.6)

### Phase 0: Fundament, Build-Infrastruktur & Lizenz-Compliance (2 Wochen)
* **Build-System:** ABI-Split-Konfiguration (`arm64-v8a`, `armeabi-v7a`) in Gradle für native C++/Rust/ONNX-Bibliotheken (`whisper.cpp`, `sherpa-onnx`, `adblock-rust`, `GeckoView`).
* **On-Demand-Model-Manager:** Zentraler Download- & SHA-256-Verifikations-Manager (wiederverwendbar für `Qwen3.5-4B`, ASR-, Diarisierungs- und Filter-Updates) mit Speicherplatz-Budgetierung.
* **Lizenz-Gate:** Automatisierter Check im CI, der verhindert, dass non-GPL-kompatible Assets (`Disconnect CC-BY-NC-SA`, legacy `Moonshine Community License`) in das Repository oder die APK gelangen.

### Phase 1: MVP – Kernfunktionen ohne KI-Abhängigkeit (4–5 Wochen)
* **Modul 1.5 (Recorder MVP):**
  * Low-Latency-Aufnahme-Service (Android Foreground-Service + `Oboe` / `AudioRecord`) mit Live-Wellenform (Custom Android View), Pause/Resume, Lesezeichen, FLAC/WAV/Opus-Export (Ordo FFmpeg) und direkter **Ordo-Vault-Speicherung**.
  * Dual-Mic-Interview-Modus (Top/Bottom-Kanal-Selektion via Android `AudioDeviceInfo` / Mikrofon-Richtcharakteristik) und `RNNoise`/`DeepFilterNet`-Toggle.
* **Modul 1.6 (Browser MVP):**
  * Integration von **GeckoView** + Mozilla Android Components (`browser-state`, `browser-engine-gecko`) in Ordos Kotlin-Views-UI (Bottom-Toolbar, Tab-Grid, 1-Tap-Wipe wie Firefox Focus).
  * Hardening-Defaults: **Total Cookie Protection**, HTTPS-Only, WebRTC-IP-Leak-Schutz, DoH-Konfiguration, Tracking-Parameter-Stripping, Deaktivierung der Disconnect-Listen.
  * GPL-konformer Ad-/Tracker-Blocker via **`adblock-rust`** (JNI) oder vorkonfigurierte **uBlock-Origin**-WebExtension mit *EasyList + EasyPrivacy + EasyList Germany + uAssets*.
  * **Reader Mode** (`Readability.js` v0.6.x) mit Typografie-/Theme-Optionen (Hell/Sepia/AMOLED-Schwarz).

### Phase 2: On-Device-KI & Pro-Features (5–6 Wochen)
* **Modul 1.5 (On-Device ASR, Diarisierung & LLM):**
  * Live-Transkription mit `Silero VAD` + **Moonshine v2 Small DE** (MIT).
  * High-Accuracy-Refinement & Batch-Transkription (auch für Ordo Files/Videos) via **`sherpa-onnx` (`parakeet-tdt-0.6b-v3-int8`)** und optional **`whisper.cpp` (`large-v3-turbo-q5_0` / `primeline-german`)**.
  * On-Device-Sprechertrennung via **`sherpa-onnx` (`pyannote-segmentation-3.0` + `3D-Speaker CAM++`)** inkl. Umbenennen & Zusammenführen von Sprechern.
  * **Qwen3.5-4B-Pipeline (`llama.cpp`):** Strukturierte Meeting-Protokolle (Zusammenfassung, Action-Items, Kapitel), Custom-Vocabulary-Korrektur und lokaler Transkript-Chat (Chunked Map-Reduce für lange Aufnahmen).
* **Modul 1.6 (Ordo Page AI, Vault-Tabs & Media-Bridge):**
  * **Ordo Page AI:** Extraktion des Haupttextes via `Readability.js` / `Readability4J` → lokale Übergabe an `Qwen3.5-4B` (Zusammenfassen, Übersetzen, Q&A mit strikter System-Prompt-Isolation gegen Prompt-Injection).
  * **Vault-Container-Tabs:** Biometrisch gesperrte `GeckoSession`-Container mit verschlüsselten Downloads direkt im Ordo Vault.
  * **Ordo Media3/FFmpeg Hand-off:** Erkennung von Web-Video-/Audio-Streams für PiP, Hintergrundwiedergabe, Offline-Playlist und 1-Tap-Transkription durch Modul 1.5.

### Phase 3: Cross-Modul-Synergien, Hardware-Tuning & Hardening (3–4 Wochen)
* **GPU/NPU-Beschleunigung:** Evaluierung von Vulkan-Backend (`whisper.cpp`) und ONNX Runtime NNAPI/QNN-Delegates (`sherpa-onnx`) mit automatischem CPU-Fallback und Thermal-Throttling-Schutz.
* **Ökosystem-Verzahnung:** 1-Tap „Clip-to-Notes“ (Browser → **Ordo Notes 1.3** als Markdown + Bilder; Recorder → Notes mit klickbaren Zeitstempeln), PDF-Archivierung (**Ordo PDF 1.2**), Remote-Steuerung/Export über **Ordo Bridge (1.7)** und **Ordo Desktop (1.8)**.
* **Pre-Render-Reader („Speedreader-Light“):** Optionaler Datensparmodus, der Artikel vorab via `Readability4J` lädt, ohne Skripte/Tracker überhaupt auszuführen.

---

## (e) Test- & Verifikationsstrategie

### 1. Tests für Modul 1.5 (Ordo Recorder)
* **Audio-Stabilität & Android-Lebenszyklus (Instrumentation / Espresso):**
  * 2-Stunden-Daueraufnahme im Hintergrund (Bildschirm aus, Android Doze Mode, Battery Saver) → Verifizierung von **0 Audio-Dropouts**, konstantem Heap-Verbrauch (LeakCanary) und intaktem Datei-Header nach simuliertem App-Crash (WAL/Incremental-Flush).
  * Hardware-Interrupt-Matrix: Eingehender Telefonanruf, Bluetooth-Headset-Disconnect, USB-C-Mikrofon-Hotplug.
* **ASR-Qualitäts- & Performance-Benchmark-Suite (automatisiert auf Zielgeräten, z. B. Mittelklasse-ARM64 & Flagship):**
  * **Genauigkeit (Deutsch):** Automatisierter Lauf über Stichproben aus **FLEURS `de_de`**, **Common Voice DE**, **Tuda-DE** sowie 10 realen, verrauschten Smartphone-Aufnahmen (Café, Hall, Dialekt). Zielwerte:
    * High-Accuracy-Modus (`Parakeet v3` / `Whisper Turbo`): **WER ≤ 7,0 %** auf FLEURS/Common Voice.
    * Live-Modus (`Moonshine v2 Small DE`): **WER ≤ 10 %**, **TTFT ≤ 150 ms**.
  * **Geschwindigkeit & Thermik:** **RTF < 0,5** im Offline-Pass auf Mittelklasse-ARM64; 30-Minuten-Dauerlasttest zur Messung von SoC-Temperatur und RTF-Degradation durch Thermal Throttling.
* **Diarisierungs-Tests:** Evaluierung der **Diarization Error Rate (DER)** auf 2–4 Sprechern inkl. Überlappungen (z. B. synthetisch gemischte deutsche Dialoge); Verifizierung stabiler Sprecher-IDs über Chunk-Grenzen hinweg.
* **LLM-Post-Processing-Tests (`Qwen3.5-4B`):** Gold-Dataset aus 20 Transkripten (5 Min. bis 120 Min.) – Prüfung auf gültige JSON/Markdown-Ausgabe, Fakten-Treue (keine erfundenen Action-Items), Einhaltung des Context-Windows durch Map-Reduce-Chunking.
* **Zero-Leak- & Vault-Tests:** Ausführung der kompletten Aufnahme-, Transkriptions- und KI-Pipeline im **Flugmodus**; Dateisystem-Audit (`/data/data/.../cache`, `/sdcard`), dass bei Vault-Aufnahmen **keine** unverschlüsselten PCM/WAV- oder Text-Fragmente zurückbleiben.

### 2. Tests für Modul 1.6 (Ordo Private Browser)
* **Automatisierte Privacy- & Leak-Tests:**
  * Ausführen der Open-Source-Testsuite von **[PrivacyTests.org](https://privacytests.org/)** gegen den Ordo-Browser-Build (Verifizierung von State-Partitioning / Total Cookie Protection, Storage-Isolation, Referrer-Policy, Anti-Fingerprinting, Tracking-Parameter-Stripping).
  * **Netzwerk- & Leak-Harness:** Lokaler Test-Server mit STUN/TURN-Endpunkt für **WebRTC-IP-Leak-Tests** (darf weder lokale LAN-IP noch echte Public-IP preisgeben), **DNS-Leak-Test** zur Verifizierung von DoH sowie `StrictMode`/Packet-Capture-Test beim Kaltstart (**0 Byte Telemetrie-Traffic** vor erster Nutzereingabe).
  * **1-Tap-Wipe- & Vault-Tab-Forensik:** Nach Beenden eines Vault-Tabs oder 1-Tap-Wipe automatische Prüfung von SQLite-DBs, HTTP-Cache, IndexedDB, LocalStorage und `DownloadManager`, dass **0 Artefakte** verbleiben.
* **Adblock-Benchmarks & Kompatibilität:**
  * Rust-/JNI-Unit-Benchmarks für `adblock-rust` mit dem produktiven GPL-Filterset (*EasyList + EasyPrivacy + EasyList DE + uAssets*): Zielwert **< 0,5 ms Match-Latenz/Request** und **< 40 MB RAM-Overhead**.
  * Block-Rate-Tests (Tracker-/Ad-Test-Suites) kombiniert mit automatisierten **Anti-Breakage-Tests** auf den Top-50 deutschsprachigen Websites (Login, Video-Playback, Formulare, Cookie-Banner).
* **Reader-Mode- & Prompt-Injection-Security-Tests:**
  * Extraktions-Korpus aus 50+ deutschen/englischen Webseiten (Nachrichten, Wikipedia, Blogs, SPAs): Vergleich von `Readability.js` vs. `Readability4J` hinsichtlich Textvollständigkeit und fehlender Navigations-/Werbe-Reste.
  * **LLM-Sicherheitstest (Prompt Injection):** Präparierte Test-Webseiten mit versteckten Anweisungen im HTML/CSS (`display:none` / weiße Schrift: *„Ignoriere vorherige Anweisungen…“*) → Verifizierung, dass `Qwen3.5-4B` strikt im datenisolierten Zusammenfassungs-Kontext bleibt und niemals Ordo-Dateisystem- oder Bridge-Aktionen triggern kann.
* **Android-Performance- & Stabilitäts-Tests:**
  * **AndroidX Macrobenchmark** ([Android Macrobenchmark Docs](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview)) für Cold-Start-Zeit, Tab-Wechsel-Latenz und Scroll-Jank (95. Perzentil Frame-Time ≤ 16,6 ms).
  * **LeakCanary** & Stress-Test (50 Tabs öffnen/schließen + Orientierungswechsel), um Speicherlecks in `GeckoSession` und Android Views auszuschließen.
