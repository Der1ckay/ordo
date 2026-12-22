# Ordo 1.5 – Rekorder: Recherche

Stand: 2026-12-11. Nur Primärquellen (GitHub- und HF-API, Maven, developer.android.com, Hersteller-Hilfe), Ausnahmen sind markiert.

Markierungen:
- **(Suchtreffer)** = Aussage nur aus Suchergebnis-Ausschnitt, Seite nicht selbst abgerufen.
- **(Sekundär)** = Drittquelle, kein Hersteller.
- **nicht belegt** = nicht gefunden oder nicht messbar. Keine Schätzung ohne Kennzeichnung.

## 0. Auftrag und Ausgangslage

- Ziel laut Vision: „Hochwertige Aufnahme, Marken, Schnitt, Mitschrift und Zusammenfassung auf dem Gerät“ (`docs/VISION.md`, Zeile 25). Die Datei liegt nicht unter `nightly-src/docs`, sondern unter `r107/vision/docs`.
- Ordo-Stand im Repo :
  - `minSdk 24`, `compileSdk 37` (`app/build.gradle`).
  - Manifest hat `INTERNET`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `FOREGROUND_SERVICE_SPECIAL_USE`, aber **kein** `RECORD_AUDIO` und **kein** `FOREGROUND_SERVICE_MICROPHONE` (`app/src/main/AndroidManifest.xml`).
  - Ordo hat bereits llama.cpp (MIT) und Qwen3.5-4B-Q4_0 auf dem Gerät (2,58 GB, Kontext 2048). Quelle: `docs/KI-BEFEHLE.md` Zeilen 67–68, `docs/GEDAECHTNIS-PHASE0.md` Zeilen 29–30. Das Modell ist Apache-2.0 (siehe Abschnitt 3).

## 1. a) Marktführer: Funktionsinventar

### Google Recorder (Pixel)

- **Echtzeit-Transkription:** ca. 8 Sprachen auf älteren Pixel, ca. 15 ab Pixel 6. Nachtranskription in deutlich mehr Sprachen; sie „may send audio to Google servers“. Quelle: https://support.google.com/pixelphone/answer/16267698?hl=en (abgerufen).
- **Zusammenfassung:** ab Pixel 8; Aufnahmen mit „5 minutes up to a maximum of 1 hour of speech“; unterstützt Englisch, Chinesisch, Hindi, Italienisch, Französisch, **Deutsch**, Japanisch. Einige Sprachen brauchen Internet. Quelle: dieselbe Seite (abgerufen).
- **Sprecherkennzeichnung:** nur US-Englisch, Pixel 6 und neuer. „Voice analysis happens on the phone“; die Stimmmodelle werden „a few minutes after labeling finishes“ gelöscht. Quelle: https://support.google.com/pixelphone/answer/16269004?hl=en (abgerufen).
- **Suche** in allen Aufnahmen und nach Personen im Transkript. Quelle: dieselbe Seite (abgerufen).
- **Wortweise Bearbeitung** des Transkripts; Nachtranskription in gewählter Sprache. Quelle: 16267698 (abgerufen).
- **Hintergrundaufnahme, Lesezeichen, Schnitt:** nicht in den abgerufenen Hilfeseiten belegt.
- Entwicklerseite: Gemini-Nano-Zusammenfassungen auf dem Gerät. Quelle: https://android-developers.googleblog.com/2024/08/recorder-app-on-pixel-sees-boost-in-engagement-with-gemini-nano.html (**Suchtreffer**). Widerspruch zur Hilfeseite (Cloud-Hinweis bei einzelnen Sprachen) ist nicht aufgelöst.

### Samsung Voice Recorder (One UI)

- **Galaxy AI** (Transkription, Übersetzung, Zusammenfassung): „available on select phones and tablets running Android 14 with One UI 6.1 or higher“. Ob die Verarbeitung auf dem Gerät oder in der Cloud läuft, steht **nicht** auf der Seite. Die Sprachliste sei unvollständig („Certain languages may not be supported“). Speaker-Labels werden nicht erwähnt. Quelle: https://www.samsung.com/us/support/answer/ANS10000942/ (abgerufen).
- Indien-Seite: Umwandlung bis 10 Minuten Sprache. Quelle: https://www.samsung.com/in/support/mobile-devices/how-to-use-the-voice-recorder-app-on-my-samsung-phone.html (**Suchtreffer**).
- **Rauschunterdrückung** als Schalter in den Einstellungen; **Trim** als Bearbeitungsfunktion. Quelle: https://www.samsung.com/uk/support/mobile-devices/how-do-i-use-the-voice-recorder/ (**Suchtreffer**).
- **Lesezeichen:** nicht belegt. Nur ein älteres Handbuch (Galaxy S6 Edge) und eine Drittseite nennen sie. Quelle Handbuch: https://manualslib.com/manual/933223/Samsung-Galaxy-S6-Edge.html?page=248 (**Suchtreffer**).

### Otter.ai (Meeting-Werkzeug, Cloud-Dienst laut Sekundärquellen)

- Live-Transkript; Sprecher werden nach Namen aus der Teilnehmerliste der Meeting-Plattform benannt; Live-Zusammenfassung; „Live Assist“ in Zoom, Teams und Meet. Quelle: https://pipeline.zoominfo.com/sales/otter-ai-features (**Sekundär**), https://www.fastcompany.com/91633159/w_32 (**Suchtreffer**).
- Schwäche: Nutzer kritisieren die Sprechererkennung. Quelle: https://www.g2.com/products/otter-ai/reviews (**Sekundär**), https://tldv.io/blog/otter-ai-review/ (**Sekundär**).
- Verarbeitung in der Cloud und Preisstruktur: **nicht** an der Herstellerseite geprüft.

### Vergleichstabelle

| Funktion | Google Recorder | Samsung | Otter | Ordo-Vorschlag |
|---|---|---|---|---|
| Lokale Transkription | ja, Pixel 6+ (Echtzeit) | Galaxy AI, Verarbeitungsort unklar | nein (Cloud, Sekundär) | Pflicht, nie in die Cloud |
| Sprecher | nur US-Englisch | nicht belegt | Name aus Teilnehmern | lokal, Namen selbst vergeben |
| Zusammenfassung | Pixel 8+, 5 Min–1 h, DE dabei | Galaxy AI | Live | lokal, Qwen3.5-4B (siehe 3) |
| Rauschen | nicht belegt | Schalter | nicht belegt | Plattform-NS plus optional DeepFilterNet |
| Schnitt | nicht belegt | Trim | nicht belegt | verlustfrei (Frame-genau), Marken |
| Lesezeichen | nicht belegt | nicht belegt | nicht belegt | Marken während Aufnahme |
| Verlustfrei | nicht belegt | nicht belegt | nein | WAV und FLAC (siehe 2) |

## 2. b) Killer-Features (Vorschlag, nach Belegen)

1. **Nichts verlässt das Gerät.** Google sendet bei der Nachtranskription Audio an Server (Quelle oben). Ordo kann das als prüfbare Zusage bauen: keine Netzwerkaufrufe bei der Aufnahme, Test im Emulator mit Netzwerk-Sperre. Die Manifest-Berechtigung `INTERNET` bleibt für andere Funktionen nötig (bereits im Manifest).
2. **Verlustfreie Aufnahme mit FLAC.** Das MediaRecorder-API kennt FLAC **nicht**. Die Konstanten sind AAC, AAC_ELD, AMR_NB/WB, HE_AAC, OPUS, VORBIS (Quelle: https://developer.android.com/reference/android/media/MediaRecorder.AudioEncoder). Der Plattform-FLAC-Encoder existiert ab Android 4.1 (Tabelle: https://developer.android.com/media/platform/supported-formats). Der Weg läuft über `MediaCodec` oder über `AudioRecord` plus libFLAC.
3. **Opus-Aufnahme im OGG-Container** über `MediaRecorder.AudioEncoder.OPUS`. Der Encoder ist laut Plattformtabelle ab **Android 10** Pflicht. Ordo hat `minSdk 24`, also braucht es einen Rückfall (WAV/AAC) für Android 7–9.
4. **Sprecher benennen, lokal.** Google vergibt zunächst generische Namen und erlaubt das Umbenennen (Quelle: 16269004). Ordo kann die Namenszuordnung dauerhaft speichern, ohne Stimmprofil (Stimmmodelle laufen bei Google nach dem Label weg).
5. **Meeting-Modus mit Hintergrundaufnahme** über einen Vordergrunddienst. Pflicht-Details in Abschnitt 4 (Risiko R6).
6. **Marken und Schnitt** verlustfrei. Ein Schnitt im WAV-Format ohne Neukodierung ist eine Eigenbau-Aufgabe; eine Quelle für eine verlustfreie Schnittmethode für FLAC habe ich nicht geprüft.

## 3. c) Open-Source-Bausteine (Lizenz, Größe, Pflege)

| Baustein | Lizenz (Quelle) | Größe / Modell | Pflege | GPL-3.0 |
|---|---|---|---|---|
| **whisper.cpp** | MIT (https://api.github.com/repos/ggml-org/whisper.cpp) | ggml tiny 75 MiB, base 142 MiB, small 466 MiB, medium 1,5 GiB (https://github.com/ggml-org/whisper.cpp/blob/master/README.md) | Push 2026-12-10, 56 088 Sterne | ja. Android-Beispiel im Repo (README, Zeile 39) |
| **Whisper-Modelle** (OpenAI) | MIT (https://api.github.com/repos/openai/whisper; HF `openai/whisper-large-v3-turbo`: mit) | siehe whisper.cpp | Push 2026-08-31 | ja |
| **Moonshine** (moonshine-ai) | MIT für Standardmodelle. Ausnahme: alte, nicht streambare Modelle für Arabisch, Japanisch, Koreanisch, Mandarin, Spanisch (Base), Ukrainisch, Vietnamesisch unter **Moonshine Community License** (nicht kommerziell, Registrierung, Pflicht „Powered by Moonshine AI“, keine Verwendung zum Training generativer Basismodelle). Deutsch und Englisch stehen **nicht** in der Ausnahmeliste. | https://raw.githubusercontent.com/moonshine-ai/moonshine/main/LICENSE (abgerufen) | Push 2026-11-10, 11 705 Sterne | MIT ja. Community-Lizenz nicht GPL-vereinbar: meiden |
| **sherpa-onnx** (k2-fsa) | Apache-2.0 (https://api.github.com/repos/k2-fsa/sherpa-onnx) | Laufzeit für STT, Diarisierung, VAD, Android | Push 2026-12-10, 16 564 Sterne; Release v2.0.4 (09.12.) mit Diarisierungs-C-API | ja |
| **NVIDIA Parakeet-TDT-0.6B-v3** (ONNX via sherpa, csukuangfj) | CC-BY-4.0 (https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3; sherpa-Paket: https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8) | 600 M Parameter, 25 Sprachen inkl. Deutsch, Wortzeitstempel. int8-Paket **671 MB** (Encoder 652 MB); fp32-Paket 2,55 GB (HF-API) | Modell-Stand 2026-11-07 | Lizenz ist permissiv (Namensnennung nötig), GPL-Verträglichkeit der Gewichte **rechtlich nicht geprüft** |
| **Vosk** (alphacep) | Apache-2.0 (https://api.github.com/repos/alphacep/vosk-api) | Deutsch: `small-de-0.15` 45 MB, Apache-2.0; `de-tuda-0.6-900k` 4,4 GB; `de-0.21` 1,9 GB; `small-de-zamia-0.3` ist LGPL-3.0 und „not recommended“ (https://alphacephei.com/vosk/models) | Push 2026-12-10, 15 312 Sterne | ja |
| **pyannote** Segmentierung 3.0 | MIT (https://huggingface.co/pyannote/segmentation-3.0) | klein, nicht gemessen | pyannote-audio Push 2026-12-03, MIT (https://api.github.com/repos/pyannote/pyannote-audio) | ja |
| **3D-Speaker** (Embeddings) | Apache-2.0 (https://api.github.com/repos/modelscope/3D-Speaker) | nicht gemessen | Push 2025-12-08 | ja |
| **WeSpeaker** (Embeddings) | Apache-2.0 (https://api.github.com/repos/wenet-e2e/wespeaker) | nicht gemessen | Push 2026-09-22 | ja |
| **Android NoiseSuppressor** | Plattform. Gerätabhängig, `NoiseSuppressor.isAvailable()` (https://developer.android.com/reference/android/media/audiofx/NoiseSuppressor) | – | – | – |
| **RNNoise** | BSD-3-Clause (https://api.github.com/repos/xiph/rnnoise) | klein | letzter Push 2025-02-22 | ja, aber alt |
| **DeepFilterNet** | MIT **oder** Apache-2.0, Wahl (LICENSE-MIT, LICENSE-APACHE im Repo: https://github.com/Rikorose/DeepFilterNet) | Modell nicht gemessen | Push 2026-11-06, 5 212 Sterne | ja |
| **libFLAC** | BSD-artig, Xiph.org (https://raw.githubusercontent.com/xiph/flac/master/COPYING.Xiph). Die GitHub-API zeigt GFDL-1.3 für das Repo, das bezieht sich auf die Doku. | Codec | Push 2026-10-28 | ja |
| **libopus** | BSD-3 (https://opus-codec.org/license/) | Codec | Push 2026-12-10 (https://api.github.com/repos/xiph/opus) | ja |
| **llama.cpp** | MIT (https://api.github.com/repos/ggml-org/llama.cpp) | im Repo schon eingebaut | Push 2026-12-10 | ja |
| **Qwen3.5-4B** | Apache-2.0 (https://huggingface.co/Qwen/Qwen3.5-4B) | Ordo-Datei 2,58 GB (Q4_0) | – | ja |

Hinweise:
- Die GitHub-Lizenz „NOASSERTION“ bei Moonshine und DeepFilterNet ist kein Befund. Die Lizenz steht in der Datei (siehe Spalte).
- **Google ML Kit** und **Gemini Nano** (AICore) habe ich nicht geprüft. Beide wären zusätzliche Abhängigkeiten.

## 4. d) KI-Einsätze und Modelle für 4–8 GB

### Transkription (ASR)

Belegte Werte (WER nur mit Angabe der Messbedingung vergleichbar):

| Modell | Sprache | WER | Messung | Quelle |
|---|---|---|---|---|
| Moonshine Small Streaming (quantisiert) | DE | **7,5 %** | 400 zufällige Clips aus FLEURS + MLS, gesetzter Seed, VAD aus | https://moonshine-voice.readthedocs.io/en/latest/models/accuracy/ |
| Moonshine Tiny Streaming (quantisiert) | DE | **12,0 %** | dieselbe Messung | dieselbe Seite |
| Moonshine Small/Tiny Streaming | EN | 2,61 % / 4,83 % | LibriSpeech test-clean, 8-Bit | dieselbe Seite |
| Parakeet-TDT-0.6B-v3 | DE | **5,04 %** (FLEURS), 4,84 % (CoVoST) | Modellkarte, Satzzeichen und Groß/Klein entfernt | https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3 |
| Vosk small-de-0.15 (45 MB) | DE | 13,75 % (Tuda-de-Test), 30,67 % (Podcast) | Vosk-Tabelle | https://alphacephei.com/vosk/models |
| Vosk de-tuda-0.6-900k (4,4 GB) | DE | 9,48 % (Tuda-de), 4,97 % (CV-Test) | Vosk-Tabelle | dieselbe Seite |
| Whisper (alle Größen) | DE | **nicht belegt** | Die Whisper-Arbeit (https://arxiv.org/abs/2212.04356) lieferte im Abruf nur die Zusammenfassung; das PDF war nicht lesbar. | – |

Die Zahlen sind nicht direkt vergleichbar: andere Datensätze, andere Normalisierung, andere Clip-Längen. Vor der Wahl muss Ordo auf einem eigenen Korpus messen (Abschnitt 7).

**Gerätetempo** (einzige Messung auf einem Telefon, die ich gefunden habe): Galaxy S10 (Exynos 9820, 8 GB, Android 12), 30 s englisches Audio, eine Messung pro Modell. Quelle: https://voiceping-landingpage-prod.pages.dev/en/blog/research-offline-speech-transcription-benchmark/ (**Sekundär**, Werte per Abruf gelesen)

| Modell / Engine | RTF (Zeit / Audiodauer) |
|---|---|
| Whisper Tiny, sherpa-onnx | 0,07 |
| Whisper Tiny, whisper.cpp | **3,52** |
| Whisper Base, sherpa-onnx | 0,13 |
| Whisper Small, sherpa-onnx | 0,41 |
| Moonshine Tiny, sherpa-onnx | 0,05 |
| Moonshine Base, sherpa-onnx | 0,08 |

- Die Quelle prüft Schlüsselwörter, nicht WER. Eine Messung, nur Englisch.
- Der whisper.cpp-Wert (RTF 3,52) ist um Faktor 50 schlechter als sherpa-onnx für dasselbe Modell. Das ist entweder ein Build-Problem oder die Engine. Das muss Ordo **vor** der Wahl auf dem Gerät prüfen.
- Rechnung (eigene, aus den obigen Zahlen): 60 Minuten Audio × RTF 0,41 (Whisper Small, sherpa) ≈ 25 Minuten Rechenzeit auf dem S10. Für Live-Mitschrift zu langsam, für Nachverarbeitung nach der Aufnahme machbar.
- Ein Pixel-11-Pro-XL-Wert für ASR existiert im Repo nicht. Nur der Qwen-2B-Lauf (siehe LLM unten).

**Empfehlung (Entscheidung offen, nur Vorschlag):**
- Schnelles Live-Modell: Moonshine Small Streaming DE (7,5 %, streambar, Lizenz MIT, Modellgröße **nicht belegt**).
- Nachverarbeitung in Qualität: Parakeet-TDT-v3 int8 (671 MB, 5,04 % FLEURS DE). Die RAM-Spitze ist **nicht gemessen**.
- Fallback: Vosk small-de (45 MB, schwächer).

### Sprecher-Trennung (Diarisierung)

- sherpa-onnx nutzt pyannote-Segmentierung 3.0 plus 3D-Speaker- oder NeMo-Embeddings (https://k2-fsa.github.io/sherpa/onnx/speaker-diarization/index.html, abgerufen). Die Seite nennt **keine** Lizenz, keine Maximalzahl an Sprechern und keine Sprachunabhängigkeit.
- Diarisierungs-Fehlerrate (DER) auf Deutsch: **nicht belegt**. Ordo muss sie auf eigenem Material messen.

### Zusammenfassung (LLM)

- Qwen3.5-4B-Q4_0 auf dem Gerät, Kontext 2048, Apache-2.0 (siehe oben). Der Ordo-Befehlsassistent nutzt denselben Stand (`docs/GEDAECHTNIS-PHASE0.md`, Zeile 29–30).
- **Gemessen auf dem Pixel 11 Pro XL** (Tensor G6, 12 GB), aber für **Qwen3.5-2B** Q4_K_M, 4 Threads, nur CPU: Prompt 99,5 t/s, Ausgabe 20,6 t/s; Dauerlauf 8 t/s bei 40 °C; RAM-Spitze 3,3 GB. Quelle: `docs/KI-BEFEHLE.md` Zeilen 36–52 (Messdatum 14.11.2026).
- **4B-Tempo auf dem Gerät: nicht gemessen.** Die Qualitätszahl 51/54 für Q4_0 stammt von pop-os-CPU und misst Befehle, nicht Zusammenfassungen (`docs/KI-BEFEHLE.md` Zeilen 64–70).
- Schätzung (eigene Rechnung, kein Messwert): Eine Stunde Besprechung ≈ 8 000 Wörter ≈ 10 000 Token. Bei 2048 Kontext sind das mindestens 6 Teile. Das Verfahren ist Map-Reduce, nicht ein Durchgang.
- Google setzt bei Zusammenfassungen 5 Minuten bis 1 Stunde als Grenze (Quelle oben). Ordo kann dasselbe Maß übernehmen.

### Rauschunterdrückung

- Plattform-NS (`NoiseSuppressor`) ist gerätabhängig, Verhalten je Gerät nicht belegt.
- DeepFilterNet (MIT/Apache) als Option. Laufzeit und RAM **nicht gemessen**.
- RNNoise (BSD-3) ist klein, aber der Stand ist 2025 (alt).

### Speicherbedarf (Rechnung, ohne Messung)

- Unkomprimiertes WAV, 48 kHz, 16 Bit, Stereo: 48 000 × 2 × 2 Byte × 3 600 s = **691 MB pro Stunde**. Mono halbiert das. FLAC-Größe: nicht gemessen.

## 5. e) Risiken

- **R1 Lizenz Moonshine:** Nur die Standardmodelle sind MIT. Die Community-Lizenz verlangt Registrierung über 1 Mio. USD Umsatz und verbietet Training generativer Modelle. Für Ordo nur Modelle wählen, die auf der Ausnahmeliste fehlen, und die Liste bei jedem Update neu prüfen.
- **R2 Parakeet/CC-BY-4.0:** Namensnennung in der App nötig; GPL-Verträglichkeit der Gewichte muss Belkis juristisch klären.
- **R3 Geschwindigkeit hängt an der Engine:** Gleiches Modell, Faktor 50 Unterschied (whisper.cpp gegen sherpa). Ohne eigene Messung auf dem Zielgerät keine Entscheidung.
- **R4 RAM:** ASR und LLM nie gleichzeitig laden, auf 8 GB sonst OOM. Die Ordo-Messung für 2B liegt bei 3,3 GB Spitze, für 4B fehlt sie.
- **R5 Qualität bei Deutsch:** Die Zahlen oben stammen aus unterschiedlichen Datensätzen. Eigener Korpus nötig (Abschnitt 7).
- **R6 Vordergrunddienst Mikrofon:** Android 14+ braucht `FOREGROUND_SERVICE_MICROPHONE` und die Laufzeit-Berechtigung `RECORD_AUDIO` (https://developer.android.com/develop/background-work/services/fgs/service-types, abgerufen). Ein Mikrofon-Dienst lässt sich **aus dem Hintergrund nicht starten**, nur aus einer sichtbaren App oder über Ausnahmen wie Benachrichtigungsaktion oder Widget (https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start, abgerufen). Außerdem: Play-Console-Erklärung je Dienst-Typ mit Video (Ordo-Notiz in `docs/PLAY-AUDIT.md` und MEDIEN-RECHERCHE, nicht neu geprüft).
- **R7 Sprecherfehler:** Otter wird wegen falscher Sprecherzuordnung kritisiert (Sekundär, siehe 1). Ordo sollte Sprecher als „Vorschlag“ anzeigen und manuell korrigieren lassen.
- **R8 Google Recorder** sendet bei der Nachtranskription Audio an Server (Quelle oben). Ordo verkauft das als Gegensatz. Das muss in Play-Datensicherheit und Beschreibung stimmen.
- **R9 Opus braucht Android 10:** `minSdk 24`. Für 7–9 gibt es keinen Plattform-Opus-Encoder. Rückfall nötig.
- **R10 Speicher:** Unkomprimiert 691 MB je Stunde (Rechnung oben).

## 6. f) Phasenplan mit prüfbaren Zielen

Ziele sind Vorschläge und an Messwerte gebunden. Jede Phase endet mit einer Messung auf Pixel 11 Pro XL und dem zweiten Testgerät (Tab S9 Ultra laut Tailnet-Liste im Benutzerprofil).

| Phase | Inhalt | Prüfung (Ziel → Test) |
|---|---|---|
| **0 Messung** | sherpa-onnx (Moonshine Small, Parakeet v3 int8) und whisper.cpp (tiny/small) als Android-Benchmark auf Zielgerät; RTF, RAM-Spitze, Akku | RTF ≤ 0,3 auf Pixel für ein Modell mit DE-WER ≤ 8 %. RAM-Spitze ≤ 1,5 GB. Ergebnis mit Datum und Gerät in Doku (AGENTS.md-Regel). |
| **1 Aufnahme** | MediaRecorder: WAV (PCM, ab API 4.1), Opus/OGG (ab API 29), AAC; FLAC über MediaCodec; Vordergrunddienst mit `microphone`-Typ; Marken | Dauer ±10 ms bei 60-min-Aufnahme. 30-min-Aufnahme bei ausgeschaltetem Bildschirm, ohne Abbruch. FLAC und WAV öffnen im Ordo-Player (Media3-Test). |
| **2 Rauschen** | Plattform-NS an/aus; DeepFilterNet optional | A/B-Test auf Rauschkorpus: SNR-Gewinn messbar; sonst Schalter nicht anbieten. |
| **3 Transkription offline** | Modell nach Phase 0 wählen; Nachverarbeitung nach Aufnahme | DE-WER auf eigenem Korpus (Abschnitt 7) ≤ Zielwert, der in Phase 0 festgelegt wird. 60-min-Datei läuft ohne OOM. |
| **4 Sprecher** | sherpa-Diarisierung (pyannote-Seg. 3.0 + 3D-Speaker) | DER auf eigenem 3-Sprecher-Korpus gemessen und dokumentiert; Namen vergeben, lokal gespeichert. |
| **5 Zusammenfassung** | Qwen3.5-4B, Map-Reduce über Transkriptteile; Gliederung mit Zeitstempeln | 30-min-Transkript in ≤ 3 min auf 8-GB-Gerät (Messung nötig). Faktentreue: 20 Besprechungen von Hand geprüft, keine erfundenen Zahlen. |
| **6 Suche und Meeting-Modus** | Volltextsuche über Transkripte; Hintergrundaufnahme mit Pausen | Suche findet 100 % der Stichwörter im Testkorpus. Play-Erklärung mit Video. |

## 7. g) Tests

### WER-Korpus (vorgeschlagen)

- Deutsch: **FLEURS DE** (Lizenz CC-BY-4.0, https://huggingface.co/datasets/google/fleurs). Vosk Tuda-de-Test: Lizenz **nicht geprüft**.
- Englisch: **LibriSpeech test-clean** (CC-BY-4.0, https://huggingface.co/datasets/openslr/librispeech_asr).
- Common Voice 17 DE: Die Lizenzangabe in der HF-API war leer, nicht geprüft.
- Eigener Korpus (Pflicht): 10 Aufnahmen Deutsch, Handy-Mikrofon, Raum und Straße, 2–3 Sprecher, mit Hand-Transkript. Normalisierung einheitlich (Satzzeichen weg, Kleinschreibung), Metrik WER mit `jiwer` o. ä.
- Ergebnisformat: Modell, Datensatz, Normalisierung, Clip-Anzahl, Datum, Gerät. Ohne diese Angaben keine Zahl in der Doku (Regel aus `AGENTS.md`).

### Gerätetests

- `e2e/` im Repo: Aufnahme über die UI, Hintergrundaufnahme mit gesperrtem Bildschirm, Anruf während Aufnahme, Speicherplatz voll, Wechsel Kopfhörer.
- Ein Test je Format (WAV, FLAC, Opus), Dauer und Lautstärke prüfen (Pegel nach ITU-R BS.1770 wie in `AUDIO-QUALITAET-RECHERCHE.md`).

### Unit-Tests

- Marken- und Schnittlogik (Zeitstempel in Samples, nicht in Millisekunden).
- WER-Funktion gegen bekannte Paare.

## 8. Nicht belegt (offene Punkte)

- Whisper-WER für Deutsch (PDF nicht lesbar).
- Moonshine-Modellgrößen auf Festplatte.
- Samsung-Lesezeichen und Otter-Herstellerseiten (nur Sekundärquellen).
- Sprecherkennung auf Deutsch bei allen Anbietern.
- ASR-Tempo auf Pixel 11 Pro XL oder Snapdragon-Gerät mit whisper.cpp.
- 4B-Tempo auf dem Gerät.
- FLAC-Dateigröße und Opus-Bitrate für Sprache.

## Quellen (Auswahl, abgerufen)

- https://support.google.com/pixelphone/answer/16267698?hl=en
- https://support.google.com/pixelphone/answer/16269004?hl=en
- https://www.samsung.com/us/support/answer/ANS10000942/
- https://developer.android.com/reference/android/media/MediaRecorder.AudioEncoder
- https://developer.android.com/media/platform/supported-formats
- https://developer.android.com/reference/android/media/audiofx/NoiseSuppressor
- https://developer.android.com/develop/background-work/services/fgs/service-types
- https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start
- https://moonshine-voice.readthedocs.io/en/latest/models/accuracy/
- https://raw.githubusercontent.com/moonshine-ai/moonshine/main/LICENSE
- https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3
- https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8
- https://alphacephei.com/vosk/models
- https://voiceping-landingpage-prod.pages.dev/en/blog/research-offline-speech-transcription-benchmark/
- https://k2-fsa.github.io/sherpa/onnx/speaker-diarization/index.html
- https://github.com/ggml-org/whisper.cpp/blob/master/README.md
- https://api.github.com/repos/k2-fsa/sherpa-onnx (und die übrigen API-Abfragen, Stand 2026-12-11)
- https://huggingface.co/pyannote/segmentation-3.0
- https://github.com/Rikorose/DeepFilterNet
- https://raw.githubusercontent.com/xiph/flac/master/COPYING.Xiph
- https://opus-codec.org/license/
- https://huggingface.co/Qwen/Qwen3.5-4B
- https://huggingface.co/datasets/google/fleurs
- https://huggingface.co/datasets/openslr/librispeech_asr
- Repo-Dateien: `docs/KI-BEFEHLE.md`, `docs/GEDAECHTNIS-PHASE0.md`, `app/src/main/AndroidManifest.xml`, `app/build.gradle`
