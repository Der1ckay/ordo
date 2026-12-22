# KI-Gesamtplan – Ordo

Stand: 11.12.2026. Geltungsbereich: alle Module 1.1 bis 1.8 aus [VISION.md](../VISION.md) sowie die Bestandsmodule, soweit sie KI nutzen. Dieser Plan legt fest, was Module gemeinsam nutzen, wie Modelle geladen, geschützt und gemessen werden. Modulpläne bleiben eigenständig.

Quellenkürzel: **G-KI** = Gemini-Gesamtplan (Abschnitt), **M1.1** bis **M1.8** = Marktrecherchen der Module (Abschnitt), **G-Zweit** = Gemini-Zweitmeinungen zu Bilder/Scanner, PDF/Notizen, Rekorder/Browser, Bridge/Desktop. Lizenzen mit "geprüft" sind am Quellcode (LICENSE-Datei oder GitHub-Lizenzfeld) bzw. an der Modellkarte (Hugging Face-Metadaten) am 11.12.2026 verifiziert. Alle anderen Zahlen stammen aus der jeweils genannten Quelle und sind nicht gemessen, sofern nicht als Messung gekennzeichnet.

## Ziel und Leitlinien

KI überall dort, wo sie einem Menschen hilft, ausschließlich auf dem Gerät als Standard. Das Basis-APK enthält 0 MB KI-Gewichte; jedes Modell lädt erst auf Abruf.

1. **Klassik zuerst.** EXIF, Histogramme, PDF-Textschicht, Hash-Duplikate, Regex und JSON-Schema bleiben deterministisch (G-KI, Abschnitt 1).
2. **Wenige Laufzeiten.** Ziel sind llama.cpp und eine Perception-Runtime (ONNX Runtime mit sherpa-onnx). Die Module nennen zusätzlich whisper.cpp, ncnn und Tesseract; das ist ungelöst (W19).
3. **Ein großes Modell im RAM.** Ein zentraler Koordinator übernimmt LRU-Entladung, Entladung nach Leerlauf und Reaktion auf Thermik (G-KI, Abschnitte 2 und 4.2).
4. **Modelle entscheiden nie über Freigaben.** Ein LLM erzeugt nur typisierte Vorschläge. Schreiben, Verschieben, Löschen und Teilen brauchen eine deterministische Vorschau und eine Bestätigung auf dem Gerät, unabhängig von der Modellausgabe (VISION, Sicherheit der Bridge; M1.7, Abschnitt 7).
5. **Messen vor Versprechen.** Kein KI-Feature wird Standard, bevor Lizenz, APK-Zuwachs, Zeit und Peak-RAM auf Referenzgeräten im Repo stehen.
6. **Ausgangsstand.** Laut G-KI und M1.5 enthält Ordo bereits llama.cpp (MIT) mit Arm KleidiAI sowie einen Befehlsassistenten mit Qwen3.5-4B Q4_0, geladen über SHA-256-geprüfte Downloads. Darauf baut der Plan auf.

## Gemeinsame Modelle und Laufzeiten

| Modell bzw. Runtime | Verwendet in Modul(en) | Aufgabe | Lizenz | Größe | Geschwindigkeit |
|---|---|---|---|---|---|
| llama.cpp (Runtime) | 1.1, 1.2, 1.3, 1.5, 1.6, 1.7 | LLM- und VLM-Laufzeit, GBNF-Grammatik | MIT (geprüft) | Binary wenige MB (G-KI 2.4) | auf dem Gerät zu messen |
| Qwen3.5-4B, Q4_0 | 1.1, 1.2, 1.3, 1.5, 1.6 | Zusammenfassung, Q&A, Schreiben, Bildfragen | Apache-2.0 (geprüft) | 2,58 GB (M1.2, M1.3; W2) | Messung nur für 2B: 99,5 t/s Prompt, 20,6 t/s Ausgabe; 4B auf dem Gerät zu messen (W3) |
| Qwen3.5-2B, Q4_0 (Stufe 2) | 1.2, 1.3, 1.5, 1.6 auf 6 bis 8 GB | wie oben, kleineres Budget | Apache-2.0 (geprüft) | ~1,21 GB (G-KI 2.2) | Messung laut M1.5 für Q4_K_M, laut G-KI 2.1 für Q4_0; Q4_0 auf dem Gerät zu messen (W3) |
| Qwen3.5-0.8B, Q4_0 (Stufe 1) | 1.2, 1.3 (nur Kurztexte) | Tags, Kurzfassung | Apache-2.0 (geprüft) | ~500 MB (G-KI 2.2) | auf dem Gerät zu messen |
| Vision-Projektor (mmproj, Qwen3.5) | 1.1, 1.2, 1.3, 1.4, 1.6 | Bild- und Diagrammfragen | Apache-2.0 über Qwen (Modell geprüft) | 367 MB (G-KI) oder 0,67 GB (M1.1), W4 | auf dem Gerät zu messen; Vision in llama.cpp strittig (W4) |
| EmbeddingGemma 2 (Text, Bild, Audio) | 1.1, 1.2, 1.3, 1.5, 1.6, 1.7 | Gemeinsamer Vektorindex (primär) | Apache-2.0 (geprüft; v1 unter Gemma-Terms, W1) | Text ~180 MB (G-KI 2.2), Rest auf dem Gerät zu messen | auf dem Gerät zu messen |
| Qwen3-Embedding-0.6B (Alternative) | 1.2, 1.3 | Text-Embedding für lange Abschnitte | Apache-2.0 (geprüft) | ~639 MB Q8_0 (G-Zweit PDF/Notizen) | auf dem Gerät zu messen |
| multilingual-e5-small (Low-RAM-Profil) | 1.2, 1.3 | Text-Embedding für Geräte mit wenig RAM | MIT (geprüft) | 60 MB (G-KI) oder 115 MB Q4 (G-Zweit), W21 | auf dem Gerät zu messen |
| sqlite-vec mit SQLite FTS5 | alle Module | Vektor- und Volltextsuche in einer Datenbank | Dual MIT oder Apache-2.0 (Lizenzdateien geprüft); SQLite gemeinfrei | < 1 MB (G-KI 2.2) | 4 bis 18 ms bei 100.000 Vektoren, 8-Bit (Projekt-README, nicht gemessen) |
| ONNX Runtime (Minimal Build) | 1.1, 1.2, 1.4 | Bild-, OCR- und Segmentierungsmodelle | MIT (geprüft) | Ziel 3,5 bis 4 MB (G-KI 2.4) | auf dem Gerät zu messen |
| sherpa-onnx | 1.3, 1.5 | ASR, VAD, Sprecher-Trennung | Apache-2.0 (geprüft) | Laufzeit auf dem Gerät zu messen | auf dem Gerät zu messen |
| Silero VAD v5 | 1.3, 1.5, Video (Bestand) | Sprachaktivität | MIT (geprüft) | 1 bis 2 MB (G-KI 2.2) | unter 1 ms je 30-ms-Frame (G-KI, nicht gemessen) |
| Moonshine Streaming, Deutsch (Small, Tiny) | 1.3, 1.5 | Live-Transkription | MIT für Deutsch (Lizenztext geprüft, W13) | Small ~123 M Parameter (G-Zweit Rekorder (c)); Datei nicht belegt | DE-WER Small 7,5 %, Tiny 12,0 % (M1.5); Tiny RTF 0,05 (Sekundärquelle, Mittelklasse-Gerät) |
| Parakeet-TDT-0.6B-v3, int8 | 1.5 (Nachverarbeitung) | Präzise Transkription, 25 EU-Sprachen | CC-BY-4.0 (geprüft) | 464 bis 671 MB (W14) | RTF unter 1,0 (G-Zweit, nicht gemessen) |
| whisper.cpp mit whisper-large-v3-turbo Q5_0 | 1.5 (Batch, mehrsprachig) | Batch-Transkription | MIT (Code und Modell geprüft) | ~547 MB (M1.5, G-Zweit) | RTF 0,30 bis 0,70 Flaggschiff (G-Zweit) gegen 3,52 bei Tiny (M1.5), W15 |
| pyannote segmentation-3.0 mit 3D-Speaker | 1.5 | Sprecher-Trennung | MIT (Modell geprüft, gated Download); 3D-Speaker Apache-2.0 laut G-Zweit | < 35 MB zusammen (G-Zweit) | RTF 0,3 bis 0,5 (G-Zweit); DER Deutsch nicht belegt |
| PP-OCRv5 Mobile (Det, Rec, Cls) | 1.1, 1.2, 1.3, 1.4 | Texterkennung, mehrsprachig | Apache-2.0 (geprüft) | ~17 bis 22 MB (G-Zweit, M1.4); Version W22 | 150 bis 400 ms je Seite CPU (G-KI 2.2, nicht gemessen) |
| Tesseract 5 mit Tesseract4Android | 1.2, 1.4 | OCR-Fallback, viele Sprachen | Apache-2.0 (geprüft) | 4,11 MB je Sprache, eng (M1.4) | mehrere 100 ms bis Sekunden je Seite (G-Zweit, nicht gemessen) |
| LaMa (Dilated, quantisiert) | 1.1, 1.4 | Objekte und Flecken entfernen | Code Apache-2.0 (geprüft), Trainingsdaten-Hinweis (G-KI) | FP16 174 MB, INT8 44 MB (Community-Export, M1.1) | NPU 48 bis 75 ms (M1.1) oder 27 bis 34 ms (G-Zweit), W5 |
| MI-GAN | 1.4 (Fingerentfernung), nur nach Vergleich | Kleine Retusche | MIT (geprüft) | 16 bis 27 MB (G-Zweit) | ~6 ms bei 512 px (G-Zweit, Herstellerangabe), W7 |
| MobileSAM | 1.1 | Ein-Tipp-Maske | Apache-2.0 (geprüft) | 40,7 MB FP32 (G-Zweit), ~50 MB (G-KI) | Encoder je Foto einmal, 41 bis 172 ms NPU (M1.1) |
| U2-Netp und MODNet | 1.1 | Freistellen | Apache-2.0 (MODNet geprüft; U2-Netp laut G-KI) | 4,7 MB und 13 bis 25 MB (G-KI 2.2) | 20 bis 60 ms (G-KI, nicht gemessen) |
| rembg mit BiRefNet_lite | 1.1 (optional, Studio-Freisteller) | Hochauflösendes Freistellen | rembg MIT, BiRefNet MIT (geprüft) | voll > 400 MB, Lite kleiner (G-Zweit Bilder 4.A) | nur auf Geräten mit viel RAM, auf dem Gerät zu messen |
| Real-ESRGAN über ncnn | 1.1, 1.4 | Hochskalieren, Entrauschen | BSD-3-Clause (geprüft); ncnn BSD-3-Clause (geprüft) | x4plus 16,7 MB INT8 oder general-x4v3 1,25 MB INT8, W6 | 66 ms oder 6,2 ms je 128-px-Kachel (NPU), W6 |
| SCUNet | 1.1 (Rauschen, Kandidat) | Blindes Entrauschen | Apache-2.0 (Repo geprüft) | ~72 MB FP32 (G-Zweit) | auf dem Gerät zu messen |
| NAFNet | 1.1 (nur wenn besser gemessen) | Entrauschen | Code MIT (geprüft); Gewichte nicht belegt, W8 | 115 bis 450 MB (G-Zweit) | auf dem Gerät zu messen |
| Depth Anything V2 Small | 1.1 (Bokeh) | Tiefenkarte | Apache-2.0 (Repo geprüft); Base und Large laut G-Zweit CC-BY-NC, W9 | 25 bis 48 MB INT8 oder FP16 (G-Zweit) | auf dem Gerät zu messen |
| YuNet und SFace (OpenCV Zoo) | 1.1 | Gesichter, Gruppierung | Apache-2.0 (Repo geprüft; Modellkarte je Modell) | YuNet 0,2 MB (M1.1) oder 0,4 bis 0,7 MB (G-Zweit Bilder 4.D) | unter 15 ms CPU mobil (G-KI, nicht gemessen) |
| SigLIP 2 ViT-B | 1.1 (Bildsuche, Alternative) | Bild-Text-Suche | Code Apache-2.0 (big_vision geprüft); Gewichte offen (M1.1) | ~86 MB INT8 (G-Zweit Bilder 4.D) | auf dem Gerät zu messen |
| Opus-MT (je Sprachpaar) | 1.2, 1.3, 1.6 | Offline-Übersetzung | Apache-2.0 (de-en geprüft) | nicht belegt | auf dem Gerät zu messen |
| TrOCR-base-handwritten | 1.3 (optional, Handschrift) | Handschrift, Englisch | MIT (geprüft); Datensatz IAM nicht geprüft (M1.3) | 334 M Parameter (G-Zweit PDF) | auf dem Gerät zu messen |
| **Ausgeschlossen:** FastSAM, DocLayout-YOLO, MuPDF, iText | – | – | AGPL-3.0 (G-KI 2.2; M1.2 3.1; M1.4 c) | – | – |
| **Ausgeschlossen:** NLLB, RMBG-1.4, EdgeFace, Depth Anything Base und Large, Disconnect-Listen | – | – | CC-BY-NC oder CC-BY-NC-SA (M1.3 3.7; G-KI 2.2; G-Zweit Bilder (c.1); G-Zweit Rekorder (c.2)) | – | – |
| **Ausgeschlossen:** MobileCLIP-Modelle, InsightFace-Modelle, EdgeSAM | – | – | Nur Forschung oder nicht kommerziell (geprüft: MobileCLIP) | – | – |
| **Ausgeschlossen:** ML Kit (Text, Digital Ink, Übersetzung, Dokumentenscanner), Gemini Nano über AICore | – | – | Proprietär, Play-Services (W11, W12) | – | – |

## Dopplungen und Zusammenlegungen

- **LLM:** Ein Modell (Qwen3.5) und ein Prompt-Cache für 1.1 (Bildbeschreibung), 1.2, 1.3, 1.5 (Protokoll), 1.6 (Seitenzusammenfassung) und 1.7 (nur lesende Protokollzusammenfassung). Wechsel über LoRA (10 bis 30 MB) statt zweitem Modell (G-KI 2.3). Aufgaben laufen nacheinander.
- **Vektorindex:** Ein Index (EmbeddingGemma 2, sqlite-vec, FTS5) für Fotos, PDFs, Notizen, Transkripte und Tabs. Hybridsuche mit Reciprocal Rank Fusion (G-Zweit PDF/Notizen, Abschnitt 4.B). Kein Modul bekommt eine eigene Vektordatenbank.
- **OCR:** Eine Engine für 1.1 (Text im Bild), 1.2 (Scan-PDF), 1.3 (Import) und 1.4 (Scan). Welche Engine, entscheidet W22.
- **Sprache zu Text:** Silero VAD plus eine sherpa-onnx-Pipeline für 1.5, das Diktat in 1.3 und Videountertitel im Bestand (G-KI 6, Phase 5). whisper.cpp nur als Batch-Option (W15).
- **Inpainting:** LaMa für 1.1 und 1.4. MI-GAN nur, wenn der Vergleich auf Testbildern gewinnt (W7).
- **Übersetzung:** Opus-MT je Sprachpaar, einmal geladen für 1.2, 1.3 und 1.6.
- **Speicherübersicht:** Der Modell-Manager zeigt pro Datei, welche Module sie nutzen. Löschen warnt dann vor dem Verlust für alle Module (G-KI 3.3).

## Laden auf Abruf

- **Auslieferung:** Das Basis-APK enthält keine Gewichte. Jedes Modell lädt nach ausdrücklichem Klick im jeweiligen Modul.
- **Netz:** Wi-Fi ist die Vorgabe (G-KI 3.2). Mobile Daten nur nach Freigabe in der Anzeige.
- **Speicher:** Vor dem Laden Größe und freien Speicher anzeigen. Ein Modell liegt gleichzeitig im RAM; Entladen nach Nutzung.
- **Löschen:** Ein-Klick-Löschen im Modell-Manager mit Hinweis, welche Module betroffen sind.
- **Prüfsumme und Herkunft:** Exakte Byte-Größe und SHA-256 stehen fest im Code. Download nur von einer fest gepinnten URL. Bei Abweichung wird die Datei verworfen (G-KI 3.3).
- **Gated Modelle:** pyannote ist bei Hugging Face gated (G-Zweit, Rekorder). Ein Download mit Konto-Token passt nicht zu einer gepinnten Anonym-URL. Offene Frage, siehe unten.
- **Lizenzhinweis je Modell:** Lizenz, Quelle und Attribution im Modell-Manager und in den Lizenzhinweisen der App. Ein Lizenz-Check-Skript schlägt bei jedem neuen Modell an, das nicht in der Liste erlaubter Lizenzen steht (Apache-2.0, MIT, BSD-3-Clause, CC-BY-4.0 für Gewichte; G-KI 2.2; Skript laut M1.1).
- **Verteilung:** Play Asset Delivery reicht für das 2,58-GB-LLM nicht, weil ein Asset Pack laut G-KI höchstens 1,5 GB fasst (Limit nicht gegengeprüft). Deshalb nutzen alle Builds, Play und F-Droid, denselben eigenen Downloader (G-KI 3.3).
- **Keine stillen Downloads:** Hintergrund-Downloads gibt es nur nach ausdrücklicher Zustimmung (G-KI 3.3).

## NPU, GPU und CPU

- **Standard:** CPU mit Arm KleidiAI und Q4_0. Der Vorteil von Q4_0 ist aus dem Projekt bekannt, die Geschwindigkeitsmessung betrifft aber Q4_K_M (W3).
- **NNAPI:** Laut Android-Dokumentation veraltet; keine neue Pipeline darauf (G-KI 4.1).
- **Vulkan:** Nur auf einer Allowlist nach bestandenem Selbsttest, weil Treiberfehler bekannt sind (G-KI 4.1). OpenCL nicht neu einführen.
- **NPU (QNN, NeuroPilot):** Nur im Play-Flavor, weil die SDK-Binärdateien proprietär sind (G-Zweit Bilder/Scanner, Abschnitt c.1). Die QNN-Laufzeit ist lizenzrechtlich nicht geprüft (M1.1). Keine Funktion darf von einer NPU abhängen.
- **Rückfallkette:** Allowlist prüfen, dann Selbsttest mit festem Prompt und Token-Vergleich. Bei Abweichung, NaN oder mehr als 5 s Wartezeit wird der Beschleuniger für diese Treiberversion gesperrt und die CPU genutzt (G-KI 4.2). Das gilt für Vision und LLM gleich.
- **Thermik:** Ein PowerManager-Listener pausiert bei MODERATE die Hintergrundindexierung und reduziert Threads von 4 auf 2. Bei SEVERE entlädt er das LLM und zeigt einen Hinweis (G-KI 4.2).
- **Geräteklassen nach RAM** (G-KI 2.1): Stufe 0 unter 3,5 GB oder ohne asimddp, nur Perception-Modelle. Stufe 1 (4 GB) mit Qwen3.5-0.8B nur für Kurztexte. Stufe 2 (6 bis 8 GB) mit Qwen3.5-2B. Stufe 3 (12 GB und mehr) mit Qwen3.5-4B. Die Budgets sind Schätzungen; Peak-Werte auf einem 4-GB-Gerät sind zu messen.
- **Hinweis:** Android meldet bei 8-GB-Geräten etwa 7,2 bis 7,8 GB, bei 4-GB-Geräten 3,5 bis 3,8 GB (G-KI 2.1). Die Stufe richtet sich nach totalMem, nicht nach dem Marketingnamen.

## Datenschutzregeln

1. **Standard: auf dem Gerät.** Die Inferenz-Engines haben keinen Netzwerkzugriff. Netz nutzt nur der Modell-Downloader mit gepinnter URL (G-KI 5.1).
2. **Cloud nur für eine ausdrücklich gewählte Aktion.** Vor dem Senden zeigt Ordo Ziel, Anbieter und Inhalt. Es gibt kein Dauer-Opt-in und keinen stillen Rückfall in die Cloud.
3. **Keine Telemetrie.** Kein Upload von Prompts, Ergebnissen oder Absturzberichten. Fehlerberichte bleiben lokal und exportiert nur der Nutzer (G-KI 3.3, 5.1).
4. **Protokolle lokal.** Das Bridge-Protokoll (1.7) und Modell-Logs liegen auf dem Gerät und enthalten keinen Vault-Klartext.
5. **Vault gesperrt.** Standardmäßig bleibt der Vault von Indexierung, OCR, Thumbnails und MCP ausgeschlossen. Optional wird er nur im RAM entsperrt; Caches, Prompt-Snapshots und Temporärbilder enthalten keinen Klartext (G-KI 5.2).
6. **Prompt Injection.** Dokumente, Webseiten, OCR-Text, Dateinamen und Transkripte gelten als untrusted. Bei solchen Eingaben sind schreibende Werkzeuge abgeschaltet (G-KI 5.4).
7. **Freigaben trifft das Modell nie.** Schreiben, Löschen, Teilen und Bridge-Zugriffe laufen über deterministische Prüfung und Bestätigung auf dem Gerät (M1.7, Abschnitt 7). Siehe W20.
8. **LAN-Offloading (1.8) nur Opt-in** nach Kopplung, mit sichtbarem Abzeichen "Verarbeitung auf Desktop-PC" und ohne Vault-Dateien (G-KI 5.5). Die Modul-Recherche 1.8 enthält dazu keinen Beleg.

## Qualität messen

- **Testsets:** Je Aufgabe ein festes Set mit DE- und EN-Material, mit Umlauten und Zahlen. Bekannte Sets: Common Voice, FLEURS, LibriSpeech (M1.5). Dazu anonymisierte Scans und Kassenbons. Trainingsdaten eines Modells sind kein Testset.
- **Schwellen** (Vorschlag, aus G-KI 7.1 übernommen und nicht gemessen): LLM-Befehle 0 gefährliche Fehler als hartes Gate, 100 % gültiges JSON, Holdout-Genauigkeit 90 % (Stufe 3) bzw. 75 % (Stufe 2). RAG: 100 % der Zitatseiten existieren, Faithfulness 0,85 oder höher.
- **Weitere Schwellen** (Vorschlag): Suche Recall@5 0,85 oder höher, DE-EN-Drift unter 5 %. OCR CER unter 2 % auf Druck und unter 8 % auf Handyfotos. ASR DE-WER unter 10 % ruhig und unter 18 % mit Nebengeräusch; Live-RTF unter 0,7, Batch unter 0,3. Bild mIoU 0,85 oder höher, kein sichtbarer Kachelrand.
- **Sicherheit:** 100 % Blockade destruktiver Aktionen aus untrusted Daten. 0 Byte ausgehender Verkehr während Inferenz (Flugmodus- und Proxy-Test). 0 Klartext-Treffer aus dem Vault in Index und Caches.
- **Systemwerte:** TTFT, Token/s kühl und nach 5 Minuten Dauerlast, Peak PSS und VmHWM (M1.5, G-KI 7.1). Peak-RAM unter der Stufengrenze, Vorschlag 1,4 GB bei 4 GB und 2,8 GB bei 6 bis 8 GB.
- **Referenz-Apps:** Jedes Modul vergleicht mit den Marktführern seiner Recherche (z. B. Acrobat und Xodo für PDF, Google Recorder und Samsung Voice Recorder für Rekorder, Brave und Firefox Focus für Browser). Gleiche Eingaben, gleiches Gerät, gleiche Stunde. Ergebnis mit Datum und Gerät im Repo.
- **Kleine Modelle bewerten sich nicht selbst.** Ein Modell prüft nie die eigene Ausgabe oder die eines gleich großen Modells. Prüfer sind deterministische Checks (Schema, Zitatseite existiert, Zeichenfehler gegen Referenztext) oder eine menschliche Stichprobe. Vision-Modelle als Bildprüfer sind höchstens Zweitmeinung, nie Gate.
- **Befunde werden Tests.** Jeder Fehler, der auf einem Gerät gefunden wird, bleibt als Testfall im Repo, wie im Projekt festgelegt.
- **Pyramide** (G-KI 7.2): Stufe 1 bei jedem PR auf CPU in unter 5 Minuten (CommandCheck, GBNF, Koordinator). Stufe 2 nightly bei Modell- oder Quantisierungsänderungen (Golden-Set, Parität Q4 gegen FP16). Stufe 3 vor jedem Minor-Release auf drei Gerätetiers (4, 8, 12 GB) mit Flugmodus-Lauf.

## Ausbaustufen

Die Reihenfolge folgt VISION und den Modul-Phasen (G-KI 6). Jede Stufe endet mit Lizenzdatei im Repo, APK-Zuwachs und Messung.

- **Phase 0 (Fundament):** Koordinator, Modell-Manager (Download, SHA-256, Löschen, Speicheranzeige), Geräteklassen-Erkennung, Lizenz-Check-Skript, Messwerkzeug. Ziel: Basis-APK ohne Gewichte; Koordinator-Tests mit Mock-Engines grün; Peak-RAM auf einem 4-GB-Gerät im Repo.
- **Phase 1 (1.1 Bilder):** Freistellen (U2-Netp, MODNet) und Radierer (LaMa INT8), nach Lizenzklärung. Ziel: Ausgabe gegen Referenzbilder innerhalb der Schwelle; Zeit und Peak je Stufe gemessen; kein KI-Schritt parallel zu einem LLM.
- **Phase 2 (1.2 PDF):** PP-OCRv5 für gescannte PDFs, EmbeddingGemma 2 für Text, Zusammenfassung und Q&A mit Seitenzitat. Ziel: 100 % gültige Zitatseiten; CER-Schwelle; Injection-Suite mit 100 % Blockade schreibender Werkzeuge.
- **Phase 3 (1.3 Notizen):** Diktat über Moonshine DE, Schreibhilfe über Qwen, JSON-Reparatur per GBNF. Ziel: 100 % gültiges JSON. Handschrift erst nach Entscheidung zu W10 und W11.
- **Phase 4 (1.4 Scanner):** OCR wiederverwenden (keine neue Datei), Schatten und Perspektive klassisch, Beleg-Extraktion per GBNF-Schema. Ziel: 100 % Schema-Treffer; Feldgenauigkeit über Schwelle; lauffähig auf 4 GB ohne LLM.
- **Phase 5 (1.5 Rekorder):** sherpa-onnx-Pipeline, Moonshine live, Parakeet als Nachverarbeitung, Sprecher-Trennung. Ziel: WER-Schwelle; Live-RTF unter 0,7; Batch unter 0,3; DER Deutsch gemessen (offen).
- **Phase 6 (1.6 Browser):** Zusammenfassung über Readability-Text, Übersetzung je Sprachpaar. Ziel: Blocker-Fehlalarme gegen einen Korpus gemessen; kein Netzverkehr außer dem Seitenaufruf; Inkognito-Tabs ohne Embedding.
- **Phase 7 (1.7 Bridge):** LLM nur lesend (Protokoll zusammenfassen). Ziel: 0 Mutationen ohne Bestätigung in der Injection-Suite; Origin- und Pfadtests bestanden.
- **Phase 8 (1.8 Desktop):** LAN-Offloading opt-in. Ziel: Vault wird nie ausgelagert (Test); Abzeichen "Verarbeitung auf Desktop-PC" sichtbar.
- **Phase 9 (2.0.0):** Gerätematrix grün, Quantisierungs-Parität, Lizenz-Skript grün, Flugmodus-Lauf ohne Fehler.

## Widersprüche – zu prüfen

Nichts davon ist still entschieden. Jede Zeile nennt beide Seiten mit Quelle; die Spalte "Vorschlag" ist ein Vorschlag, keine Entscheidung.

| Nr | Gegenstand | Seite A (Quelle) | Seite B (Quelle) | Vorschlag |
|---|---|---|---|---|
| W1 | EmbeddingGemma | G-KI 2.2 und G-Zweit PDF/Notizen 4.B: v2 Apache-2.0 (HF-Modellkarte bestätigt) | M1.2, M1.3: 300M unter Gemma-Terms (v1, geprüft); v2 dort unbekannt | v2 nehmen, v1 ausschließen; Gewichtelizenz vor Auslieferung erneut prüfen |
| W2 | Größe Qwen3.5-4B Q4_0 | G-KI 2.2: 2,58 GB; M1.2, M1.3: 2,58 GB (GGUF-Seite) | G-Zweit PDF/Notizen 4.A: 1,5 bis 1,9 GB | 2,58 GB als Vorgabe, Abweichung messen |
| W3 | Tempo und Quantisierung | G-KI 2.1 ordnet die Messung 99,5 t/s Prompt und 20,6 t/s Ausgabe der Q4_0-Zeile zu | M1.5 (Messdatum 14.11.2026): dieselbe Messung als Q4_K_M; 4B nicht gemessen (M1.2, M1.3, M1.5); 4B laut G-KI 2.2: 15 bis 30 t/s, G-Zweit PDF/Notizen (4.A): 15 bis 25 t/s | Quantisierung der Messung klären; Q4_0 und 4B auf dem Gerät messen, bevor Tempo versprochen wird |
| W4 | Vision-Projektor | G-KI 2.2: 367 MB (Q8_0), Bildkodierung 1 bis 3 s | M1.1 (Community-GGUF): 0,67 GB; Vision in llama.cpp "nicht belegt"; G-Zweit Bilder 4.D: llama-mtmd mit --mmproj | Größe und Unterstützung mit einem Build-Test prüfen |
| W5 | LaMa-Tempo | G-Zweit Bilder 4.B: 27 bis 34 ms NPU (Snapdragon 8 Elite); G-KI 2.2: 0,8 bis 2,5 s CPU | M1.1 c: 48 bis 75 ms NPU (Qualcomm-Messung auf anderen Geräten) | NPU-Werte nicht übertragbar; CPU-Wert auf Gerät messen |
| W6 | Real-ESRGAN-Variante | G-Zweit Bilder 4.C: general-x4v3, 1,25 MB INT8, 6,2 ms je 128-px-Kachel (NPU) | G-KI 2.2 und M1.1 c: x4plus, 16,7 MB INT8; M1.1 c: 66 ms je Kachel (NPU); G-KI 2.2: 0,5 bis 2 s je Kachel | Variante nach Qualität und Größe wählen; beide messen |
| W7 | Radierer und Fingerentfernung | G-Zweit Bilder 4.B: MI-GAN (MIT, 16 bis 27 MB) | M1.1 d, M1.4 d und G-KI 2.2: LaMa | Vergleich auf Testbildern (SSIM und Zeit), dann entscheiden |
| W8 | Rauschen NAFNet | M1.1 c: Code MIT (Repo-Lizenz geprüft), nur wenn besser | G-Zweit Bilder (c.1): Megvii-Gewichte mit Einschränkung; im Repo kein Gewichtehinweis gefunden | NAFNet ausschließen, bis Gewichtelizenz belegt ist; SCUNet (Apache-2.0, Repo geprüft) als Kandidat |
| W9 | Depth Anything V2 | G-Zweit Bilder 4.C: nur Small Apache-2.0 | G-Zweit Bilder (c.1): Base und Large CC-BY-NC; Repo-Lizenz Apache-2.0 (geprüft) | Nur Small; Modellkarte je Variante prüfen |
| W10 | Handschrift-OCR-Qualität | G-Zweit Bilder 4.E: PP-OCRv5 Handschrift Englisch 49,44 % | G-Zweit PDF/Notizen 4.C: "hohe Handschrift-Scores", etwa 0,84 Englisch | Messgröße klären, eigener Korpus; Handschrift vorerst nicht Standard |
| W11 | Handschrifterkennung mit ML Kit | M1.3 3.3: Digital Ink in Phase 1 mit ML Kit prüfen | M1.2 3.4, M1.4 c: ML Kit ausgeschlossen (Play-Services, F-Droid, Modellbedingungen) | Keine ML-Kit-Modelle im Build; Entscheidung dokumentieren |
| W12 | Gemini Nano über AICore | M1.3 3.8: optionaler Pfad auf unterstützten Geräten | G-KI 4.1: nicht als offener Kern für GPL-App nutzbar | Gar nicht oder nur optional im Play-Flavor; Entscheidung nötig |
| W13 | Moonshine-Lizenz | M1.5 d: Ausnahme "nicht kommerziell" | G-Zweit Rekorder (c): Umsatzgrenze 1 Mio. USD, ältere Nicht-EN-Modelle allgemein | Lizenztext geprüft: Ausnahmeliste nur Arabisch, Japanisch, Koreanisch, Mandarin, Spanisch, Ukrainisch, Vietnamesisch; Deutsch ist MIT |
| W14 | Parakeet-Größe und WER | M1.5 d: 671 MB int8, 5,04 % (FP32) | G-Zweit Rekorder (c): 464 MB Archiv, 640 MB entpackt, 6,84 % int8; G-KI 2.2: 650 MB | Größe und WER der int8-Variante auf eigenem Korpus messen |
| W15 | whisper.cpp-Tempo | G-Zweit Rekorder (c): RTF 0,30 bis 0,70 (large-v3-turbo), 0,20 bis 0,40 (small); G-KI 2.2: small 0,3 bis 0,6 | M1.5 d: tiny RTF 3,52 gegen sherpa 0,07 (Sekundärquelle, Mittelklasse-Gerät) | Build- oder Engine-Problem klären, bevor whisper.cpp eingeplant wird |
| W16 | Whisper-small-Größe | G-KI 2.2: 240 MB | G-Zweit Rekorder (c): 180 bis 190 MB (Q5_0); M1.5: 466 MiB (Standardgewicht) | Quantisierung in jeder Angabe nennen |
| W17 | Whisper-WER Deutsch | G-Zweit Rekorder (c): small FLEURS DE etwa 6,9 % (arXiv) | M1.5 d: nicht belegt (PDF nicht lesbar) | Nicht verwenden, bis gemessen |
| W18 | sqlite-vec-Lizenz | M1.2, M1.3: Apache-2.0 (GitHub-Lizenzfeld) | G-KI 2.2 und G-Zweit: Dual MIT oder Apache-2.0; beide Lizenzdateien vorhanden (geprüft) | Dual-Lizenz gilt; beide GPL-kompatibel, kein Konflikt |
| W19 | Zahl der Laufzeiten | G-KI 2.4: Ziel genau zwei Runtimes | M1.5: whisper.cpp; M1.1: ncnn; M1.2 und M1.4: Tesseract, RapidOCR; G-KI 2.4: LiteRT als optionaler Beschleuniger | Obergrenze festlegen: zwei, wenn whisper.cpp, ncnn und Tesseract entfallen; sonst bewusst erweitern |
| W20 | Modell als Freigabe-Instanz | G-KI 1 (Zeile 1.7): Intent- und Risikobewertung durch lokales LLM als Policy-Filter; G-Zweit Bridge (b.2.C, d.2): Qwen als PII-Filter | M1.7, Abschnitt 7: "hier darf kein Modell entscheiden"; Klassifikator nur als Warnhinweis | Hauptkonflikt. Vorschlag: Modell nie als Freigabe; PII-Filter nur als Vorschlag mit Pflicht-Bestätigung |
| W21 | multilingual-e5-small | G-KI 2.2: etwa 60 MB (Text) | G-Zweit PDF/Notizen 4.B: etwa 115 MB (Q4_K), 126 MB (Q8_0) | Größe auf Gerät messen; Lizenz MIT (geprüft) |
| W22 | OCR-Version | M1.2 3.3: PP-OCRv6 (tiny, small, medium), Android-Beispiel ab minSdk 26 | M1.4 c, G-KI 2.2, G-Zweit: PP-OCRv5 | Version festlegen und Lizenz und Größe dieser Version prüfen |
| W23 | Desktop-Framework | G-Zweit Bridge (c.1): Compose Multiplatform empfohlen; Tauri 5 bis 15 MB | M1.8 5.1: Spike mit beiden; Tauri 8,6 MiB (Drittquelle); Compose "nicht belegt" | Spike aus M1.8 Phase 0 entscheidet, nicht die Empfehlung |
| W24 | GeckoView-Größe und Pflege | G-Zweit Rekorder (c.2): 84 bis 88 MB je ABI | M1.6 e (R1, R2): rund 94 MB je AAR; Repo seit Juni 2024 ohne Push | Größe messen; Pflegerisiko vor Einsatz klären |
| W25 | Diarisierung-Lizenz | G-KI 2.2: Pyannote-Gewichte auf HF-Lizenz prüfen | G-Zweit Rekorder (c): MIT (Modellkarte geprüft), gated Download | MIT bestätigt; Download-Weg offen (siehe unten) |

## Offene Fragen

- **Schutz-Funktionen:** Die Zweitmeinung dazu (gemini-schutz) ist leer (0 Byte) und wurde nicht bewertet. Ebenso leer sind die Zweitmeinungen zu Bridge/Desktop (Copilot), PDF (Cursor) und Rekorder/Browser (Grok). Ihre Inhalte fehlen; die Bewertung stützt sich nur auf die Gemini-Texte und die Modul-Recherchen.
- **Fehlende Messungen:** 4B-Tempo; Peak-RAM auf 4- und 8-GB-Geräten; Akkuverbrauch; ASR-Tempo auf NPU-Geräten; DER Deutsch; Whisper-Tempo ohne Build-Problem.
- **Gated Modell mit Pin-URL:** pyannote verlangt ein Konto. Wie kommt das Gewicht in den Download, ohne Konto-Token in der App? Eigener Spiegel nach Prüfung der Lizenz ist eine Option, aber eine Rechtsfrage.
- **HTR-Modell:** Kein Modell mit klarer Lizenz und Telefongröße für Deutsch verifiziert; IAM-OnDB-Datenlizenz ungeprüft (M1.3).
- **ML-Kit-Modelle und GPL:** Juristische Klärung, ob Modelle unter ML-Kit-Bedingungen (Auslesen verboten) mit GPL-3.0-Weitergabe vereinbar sind (M1.2, M1.3).
- **Play-Richtlinien:** Meldeweg für KI-generierte Inhalte und Data-Safety-Angaben (G-KI 3.3) sind nicht geprüft. Die Play-Limits (G-KI 3.1) ebenfalls.
- **16-KB-Ausrichtung:** Für ncnn, ONNX Runtime, whisper.cpp, sherpa-onnx und llama.cpp nicht geprüft (G-KI 3.1, M1.6 R3).
- **SQLCipher:** Die Lizenz ist nicht bestätigt (M1.3). Der verschlüsselte Vault-Index hängt daran.
- **LAN-Offloading (1.8):** Die KI-Teile fehlen in der Modul-Recherche; der Gesamtplan nennt sie ohne Beleg (G-KI 6, Phase 8).
- **Vault-Index und Sperre:** Ob ein Vault-Index ohne Klartext tragbar ist, ist offen (G-KI 5.2, optional).

## Quellen

Quell-URL aus den Eingaben mit KI-Bezug (Modelle, Laufzeiten, Lizenzen, Benchmarks, Prompt-Injection-Forschung). Alphabetisch, drei pro Zeile.

https://acode.app/ https://api.github.com/repos/Acode-Foundation/Acode https://api.github.com/repos/adaptech-cz/Tesseract4Android
https://api.github.com/repos/asg017/sqlite-vec https://api.github.com/repos/browsermt/bergamot-translator https://api.github.com/repos/ggml-org/llama.cpp
https://api.github.com/repos/ggml-org/whisper.cpp https://api.github.com/repos/gsantner/markor https://api.github.com/repos/tesseract-ocr/tesseract
https://apryse.com/products/core-sdk/android https://arxiv.org/abs/2109.10282 https://arxiv.org/abs/2307.03172
https://arxiv.org/abs/2506.05176 https://arxiv.org/abs/2507.05595 https://arxiv.org/abs/2603.24373
https://arxiv.org/html/2605.27435 https://blog.adobe.com/en/publish/2020/12/10/adobe-delivers-enhanced-pdf-reading-experience-for-accessibility https://blog.google/
https://developer.android.com/develop/ui/views/touch-and-input/stylus-input/create-ink-experience https://developer.android.com/develop/ui/views/touch-and-input/stylus-input/stylus-input-in-text-fields https://developer.android.com/guide/practices/page-sizes
https://developer.android.com/identity/sign-in/biometric-auth https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview https://developers.google.com/ml-kit/genai/summarization/android
https://developers.google.com/ml-kit/language/translation/android https://developers.google.com/ml-kit/terms https://developers.google.com/ml-kit/vision/digital-ink-recognition
https://developers.google.com/ml-kit/vision/digital-ink-recognition/android https://dl.acm.org/doi/10.1145/1571941.1572114 https://github.com/Acode-Foundation/Acode
https://github.com/asg017/sqlite-vec https://github.com/ggml-org/llama.cpp
https://github.com/ggml-org/llama.cpp/blob/master/docs/android.md https://github.com/gsantner/markor https://github.com/json-schema-org/JSON-Schema-Test-Suite
https://github.com/microsoft/onnxruntime https://github.com/moonshine-ai/moonshine https://github.com/PaddlePaddle/PaddleOCR
https://github.com/unum-cloud/usearch https://help.obsidian.md/bases https://helpx.adobe.com/acrobat/mobile/view-manage-files/liquid-mode.html
https://huggingface.co/BAAI/bge-m3 https://huggingface.co/google/embeddinggemma-2 https://huggingface.co/google/embeddinggemma-300m
https://huggingface.co/Helsinki-NLP/opus-mt-de-en https://huggingface.co/intfloat/multilingual-e5-small https://huggingface.co/microsoft/table-transformer-detection
https://huggingface.co/microsoft/trocr-base-handwritten https://huggingface.co/Qwen/Qwen3-Embedding-0.6B https://huggingface.co/Qwen/Qwen3.5-4B
https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2 https://huggingface.co/unsloth/Qwen3.5-4B-GGUF https://macrumors.com/2023/08/09/goodnotes-6-ai-powered-handwriting-spellcheck
https://obsidian.md/ https://obsidian.md/changelog/2026-12-02-mobile-v1.16.0/ https://obsidian.md/features
https://obsidian.md/help/android https://obsidian.md/help/mobile https://obsidian.md/plugins
https://obsidian.md/pricing https://pdfexpert.com/ https://pdfexpert.com/features
https://pdfexpert.com/pricing https://play.google.com/store/apps/eventdetails/4828833334950447403 https://raw.githubusercontent.com/ggml-org/llama.cpp/master/grammars/README.md
https://raw.githubusercontent.com/ggml-org/whisper.cpp/master/models/README.md https://raw.githubusercontent.com/gsantner/markor/master/LICENSE.txt https://raw.githubusercontent.com/gsantner/markor/master/README.md
https://readdle.com/blog/pdf-expert https://ushl.samsung.com/us/support/answer/ANS10000941 https://www.adobe.com/acrobat/mobile/acrobat-reader.html
https://www.adobe.com/acrobat/pricing.html https://www.apache.org/licenses/GPL-compatibility.html https://www.gnu.org/licenses/license-list.html
https://www.gnu.org/licenses/license-list.html#MPL-2.0 https://www.obsidian.md/license https://www.paddleocr.ai/latest/en/version3.x/inference_deployment/cross_platform/android_deployment.html
https://www.samsung.com/global/galaxy/what-is/galaxy-ai/ https://www.samsung.com/us/support/answer/ANS10001384/ https://www.samsung.com/us/support/answer/ANS10003344/
https://www.samsung.com/us/support/owners/app/samsung-notes/ https://www.sqlite.org/copyright.html https://www.sqlite.org/fts5.html
https://www.xodo.com/ https://xodo.com/ https://xodo.com/mobile-app
https://xodo.com/pricing

## Dritte Meinung (Codex, 11.12.2026)

[quellen/codex-ki-plan.md](quellen/codex-ki-plan.md) empfiehlt dieselbe Richtung mit einer schärferen Architektur:
ein zentraler KI-Koordinator für Modelle, Speicher, Wärme, Vorrang und Abbruch; genau zwei Laufzeiten
(`llama.cpp` für das Sprachmodell, ONNX Runtime für Bild-, Sprach- und Einbettungsmodelle); Produktaussagen nur aus
eigenen Messungen mit Datum, Modell-Hash, Gerät, SoC, Android-Version, Threads und Beschleuniger.
