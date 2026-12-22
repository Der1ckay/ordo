# Ordo – Roadmap

<!-- Automatisch von utils/roadmap.py aus GitHub-Daten und utils/coverage-check.py erzeugt. Nicht von Hand ändern. -->

Ordos Versionsplan: **1.0.x** bringt Fehlerbehebungen und Härtung. Jede Minor-Version hat ein großes Thema: **1.1.0 Ordo Bilder**, **1.2.0 PDF**, … **2.0.0** bedeutet 100 % Abdeckung in allen unten aufgeführten Paketen; danach erscheint die visuelle Überarbeitung als Ordo 2.0. Das Ziel hinter allen Versionen steht in der [Vision](VISION.md).

Stand der neuesten Quelldaten: **2026-12-18**.

## Aktuelle Version

[v1\.1\.3](https://github.com/BEKO2210/ordo/releases/tag/v1.1.3) – Ordo 1\.1\.3 (2026-12-18)

## Nächster Meilenstein: [1\.0\.9](https://github.com/BEKO2210/ordo/milestone/13)

Fortschritt: `▓▓▓▓▓ 1/1`

Small fixes after 1.0.8

Offene Issues:
- Keine.

## [1\.1\.0 – Ordo Bilder](https://github.com/BEKO2210/ordo/milestone/3)

Fortschritt: `▓▓▓▓▓ 23/23`

A full photo studio, not just a viewer: gallery with albums, timeline, map and search; fast viewer (RAW, HEIC, AVIF, JPEG XL, animated, 16-bit); non-destructive editor with crop/rotate/perspective, curves, levels, HSL, white balance, selective adjustments, healing, filters and LUTs, text and drawing, layers and masks, batch edits; on-device AI (background removal, upscaling, object eraser, auto-enhance). Reuse GPL-compatible open source wherever it is the best.

Issues:
- [\#332 Bilder: gallery timeline of all pictures, grouped by date](https://github.com/BEKO2210/ordo/issues/332) · geschlossen · `enhancement`
- [\#333 Bilder: albums \(folders\) and search by name and date](https://github.com/BEKO2210/ordo/issues/333) · geschlossen · `enhancement`
- [\#334 Bilder: open HEIC, AVIF, JPEG XL and RAW everywhere](https://github.com/BEKO2210/ordo/issues/334) · geschlossen · `enhancement`
- [\#335 Bilder: show Ultra HDR photos as HDR](https://github.com/BEKO2210/ordo/issues/335) · geschlossen · `enhancement`
- [\#336 Bilder: format test library and format matrix run](https://github.com/BEKO2210/ordo/issues/336) · geschlossen · `enhancement`
- [\#337 Bilder phase 2: non\-destructive editing basics](https://github.com/BEKO2210/ordo/issues/337) · geschlossen · `enhancement`
- [\#347 Bilder editor: first preview takes several seconds](https://github.com/BEKO2210/ordo/issues/347) · geschlossen · `enhancement`
- [\#349 Bilder: gallery and file\-list thumbnails show the edited picture](https://github.com/BEKO2210/ordo/issues/349) · geschlossen · `enhancement`
- [\#350 Bilder editor: edit HEIC, AVIF and JPEG XL pictures](https://github.com/BEKO2210/ordo/issues/350) · geschlossen · `enhancement`
- [\#352 Bilder editor: apply \.cube LUTs](https://github.com/BEKO2210/ordo/issues/352) · geschlossen · `enhancement`
- [\#353 Bilder: copy and paste edits, apply to many pictures](https://github.com/BEKO2210/ordo/issues/353) · geschlossen · `enhancement`
- [\#354 Bilder editor: brush and gradient masks for local adjustments](https://github.com/BEKO2210/ordo/issues/354) · geschlossen · `enhancement`
- [\#355 Bilder editor: healing and removing small spots](https://github.com/BEKO2210/ordo/issues/355) · geschlossen · `enhancement`
- [\#365 Bilder editor: calm, compact panels \(icon actions, area pins\)](https://github.com/BEKO2210/ordo/issues/365) · geschlossen
- [\#366 Bilder editor: highlights, shadows, whites and blacks](https://github.com/BEKO2210/ordo/issues/366) · geschlossen
- [\#367 Bilder editor: vignette, grain and sharpening](https://github.com/BEKO2210/ordo/issues/367) · geschlossen
- [\#369 Bilder editor: live histogram with clipping warning](https://github.com/BEKO2210/ordo/issues/369) · geschlossen
- [\#370 Bilder editor: one\-tap Auto](https://github.com/BEKO2210/ordo/issues/370) · geschlossen
- [\#373 Bilder editor: distinct tool icons](https://github.com/BEKO2210/ordo/issues/373) · geschlossen
- [\#378 Betrachter: Glas\-Aktionsleiste unten mit Bearbeiten, Teilen, Löschen](https://github.com/BEKO2210/ordo/issues/378) · geschlossen · `enhancement`
- [\#379 Bilder als eigenständige App: eigenes App\-Symbol, in den Einstellungen zuschaltbar](https://github.com/BEKO2210/ordo/issues/379) · geschlossen · `enhancement`
- [\#386 Bilder editor: sichtbarer Vorher/Nachher\-Knopf](https://github.com/BEKO2210/ordo/issues/386) · geschlossen · `enhancement`
- [\#391 Startseite „Zuletzt“: Bilder aus Messengern öffnen nicht; Reihe erreicht nie Anfang und Ende](https://github.com/BEKO2210/ordo/issues/391) · geschlossen · `bug`

## [1\.1\.1 – Härtung](https://github.com/BEKO2210/ordo/milestone/14)

Fortschritt: `▓▓▓░░ 8/11`

Nach Ordo Bilder: alle Ansichten komplett härten, verbessern und debuggen (Sichtprüfung jeder Ansicht auf A15, S21, Tab, Pixel; Abstände, Typografie, Umbrüche, Fortschrittsanzeigen, Abstürze).

Issues:
- [\#340 Bilder phase 5: hardening](https://github.com/BEKO2210/ordo/issues/340) · offen · `enhancement`
- [\#359 Bilder: measure the batch paste/export with 500 pictures](https://github.com/BEKO2210/ordo/issues/359) · geschlossen · `enhancement`
- [\#387 Galerie: Platzhalter für fehlende oder fehlgeschlagene Vorschaubilder](https://github.com/BEKO2210/ordo/issues/387) · geschlossen · `enhancement`
- [\#388 Analyse: Karten in Karten, einheitliche Zeilen, keine Umbrüche mitten im Wort](https://github.com/BEKO2210/ordo/issues/388) · geschlossen · `enhancement`
- [\#389 Analyse: Fortschritt bleibt beim ersten Lauf bei „Duplikate“ 35 % stehen und springt dann auf 100 %](https://github.com/BEKO2210/ordo/issues/389) · geschlossen · `bug`
- [\#390 Härtung 1\.1\.1: jede Ansicht prüfen, verbessern, debuggen](https://github.com/BEKO2210/ordo/issues/390) · offen · `enhancement`
- [\#393 Analyse: Ordner doppelt \(„Camera“ zweimal, „Android \(1\)“ und „Android \(2\)“ mit gleicher Größe\)](https://github.com/BEKO2210/ordo/issues/393) · geschlossen · `bug`
- [\#394 Analyse: Monatsbeschriftung „Neu pro Monat“ überlappt \(JanFebMär…\)](https://github.com/BEKO2210/ordo/issues/394) · geschlossen · `bug`
- [\#405 e2e: file\-search\-options and settings\-more green on a device](https://github.com/BEKO2210/ordo/issues/405) · geschlossen
- [\#409 Music covers: Coil reads the file date on the main thread](https://github.com/BEKO2210/ordo/issues/409) · geschlossen
- [\#411 1\.1\.0 review: findings for 1\.1\.1](https://github.com/BEKO2210/ordo/issues/411) · offen

## [1\.1\.5 – Ordo Bilder Pro](https://github.com/BEKO2210/ordo/milestone/15)

Fortschritt: `▓▓▓░░ 7/9`

Editor depth after the 1.1.0 release: effect fine controls, export choices, noise reduction, colour grading, own Looks, clarity/texture/dehaze, layers, on-device AI.

Issues:
- [\#338 Bilder phase 3: masks, healing, layers, LUTs, batch](https://github.com/BEKO2210/ordo/issues/338) · offen · `enhancement`
- [\#339 Bilder phase 4: on\-device AI \(cut\-out, object eraser, upscaling\)](https://github.com/BEKO2210/ordo/issues/339) · offen · `enhancement`
- [\#356 Bilder editor: layers with opacity](https://github.com/BEKO2210/ordo/issues/356) · geschlossen · `enhancement`
- [\#368 Bilder editor: clarity, texture and dehaze](https://github.com/BEKO2210/ordo/issues/368) · geschlossen
- [\#371 Bilder editor: save own Looks from the current edit](https://github.com/BEKO2210/ordo/issues/371) · geschlossen
- [\#372 Bilder editor: colour grading for shadows, midtones and highlights](https://github.com/BEKO2210/ordo/issues/372) · geschlossen
- [\#374 Bilder editor: noise reduction](https://github.com/BEKO2210/ordo/issues/374) · geschlossen
- [\#375 Bilder export: format, size and metadata choices](https://github.com/BEKO2210/ordo/issues/375) · geschlossen
- [\#385 Bilder editor: Feinparameter für Effekte \(Vignette Mitte/Kante, Körnung Größe, Schärfen Radius/Maskierung\)](https://github.com/BEKO2210/ordo/issues/385) · geschlossen · `enhancement`

## [1\.2\.0 – PDF](https://github.com/BEKO2210/ordo/milestone/4)

Fortschritt: `░░░░░ 0/0`

A complete PDF suite: fast reader with search, outline, night mode, reflow; highlights, notes, ink; fill and sign forms; merge, split, reorder, compress, password; images to PDF; on-device AI summary and questions about a document.

Issues:
- Keine.

## [1\.3\.0 – Notizen &amp; Editor](https://github.com/BEKO2210/ordo/milestone/6)

Fortschritt: `░░░░░ 0/0`

Notes and a real editor: Markdown with live preview, rich notes with checklists and attachments, code editor with syntax highlighting for common languages, JSON/YAML/XML validate-format-query, diff, large files; on-device AI to write, explain, fix and convert.

Issues:
- Keine.

## [1\.4\.0 – Scanner](https://github.com/BEKO2210/ordo/milestone/7)

Fortschritt: `░░░░░ 0/0`

Camera scanner at app-store level: edge detection, perspective, cleanup, multi-page to PDF, on-device OCR (searchable PDF, copy text), QR and barcode reading and creating, ID/receipt modes.

Issues:
- Keine.

## [1\.5\.0 – Rekorder](https://github.com/BEKO2210/ordo/milestone/8)

Fortschritt: `░░░░░ 0/0`

Voice recorder with high-quality formats, markers, trimming, background recording, on-device transcription and summaries, speaker labels where possible.

Issues:
- Keine.

## [1\.6\.0 – Browser](https://github.com/BEKO2210/ordo/milestone/9)

Fortschritt: `░░░░░ 0/0`

Private browser: tracker and ad blocking, reader mode, downloads straight into Ordo's folders, tabs, bookmarks, no telemetry; files and media from the web open in Ordo's own viewers.

Issues:
- Keine.

## [1\.7\.0 – Ordo Bridge \(MCP\)](https://github.com/BEKO2210/ordo/milestone/10)

Fortschritt: `░░░░░ 0/0`

Connect AI agents (Claude Code, Codex, others) to the phone over Wi-Fi via MCP: pairing code, read-only first, every change confirmed on the phone, delete only to the trash, visible audit log, one-tap disconnect.

Issues:
- Keine.

## [1\.8\.0 – Ordo Desktop](https://github.com/BEKO2210/ordo/milestone/11)

Fortschritt: `░░░░░ 0/0`

Desktop companion for Windows (.exe), Linux and macOS: manage the phone's files over the Bridge, live view of the phone screen, drag and drop, same confirmations and audit log.

Issues:
- Keine.

## [2\.0\.0](https://github.com/BEKO2210/ordo/milestone/5)

Fortschritt: `░░░░░ 0/1`

Everything at 100 %: all logic packages fully covered, every device and format suite green for weeks, no open bugs; then the visual overhaul ships as 2.0

Issues:
- [\#298 Hardening: logic packages to at least 80 % line coverage](https://github.com/BEKO2210/ordo/issues/298) · offen

## [3\.0\.0 – Ordo Schutz](https://github.com/BEKO2210/ordo/milestone/12)

Fortschritt: `░░░░░ 0/0`

Protection for people who are not tech-savvy (parents, grandparents): on-device malware/APK scanner, stalkerware and spy-app detection (Spyhound know-how), scam and phishing link warnings in browser and downloads, permission audit (camera, microphone, location, accessibility, device admin), room check for hidden cameras (camhound), a simple safe mode with confirmations, and remote help for family over Ordo Bridge. Nothing leaves the phone without consent.

Issues:
- Keine.

## Veröffentlichte Versionen

- [v1\.1\.3](https://github.com/BEKO2210/ordo/releases/tag/v1.1.3) (2026-12-18) – Ordo 1\.1\.3: Ordo 1\.1\.3 – fixes:
- [v1\.1\.2](https://github.com/BEKO2210/ordo/releases/tag/v1.1.2) (2026-12-17) – Ordo 1\.1\.2: Ordo 1\.1\.2 – picture editor with AI:
- [v1\.1\.1](https://github.com/BEKO2210/ordo/releases/tag/v1.1.1) (2026-12-14) – Ordo 1\.1\.1: Ordo 1\.1\.1 – more precise, more solid:
- [v1\.1\.0](https://github.com/BEKO2210/ordo/releases/tag/v1.1.0) (2026-12-14) – Ordo 1\.1\.0: \*\*Ordo 1\.1\.0 – Ordo Bilder\*\* \(versionCode 100151\): a gallery and a non\-destructive picture editor, built into Ordo and on the home screen as its own app\.
- [v1\.0\.8](https://github.com/BEKO2210/ordo/releases/tag/v1.0.8) (2026-12-12) – Ordo 1\.0\.8: \*\*Ordo 1\.0\.8\*\* – home tiles you can hide, video thumbnails in the trash, and fixes for archives and AI commands\.
- [v1\.0\.7](https://github.com/BEKO2210/ordo/releases/tag/v1.0.7) (2026-12-11) – Ordo 1\.0\.7: \*\*Ordo 1\.0\.7\*\* – a fix update for archives, music and the trash\.
- [v1\.0\.6](https://github.com/BEKO2210/ordo/releases/tag/v1.0.6) (2026-12-09) – Ordo 1\.0\.6: \*\*Ordo 1\.0\.6\*\* – a stability update: crashes found by long random\-input runs fixed, plus visual polish\.
- [v1\.0\.5](https://github.com/BEKO2210/ordo/releases/tag/v1.0.5) (2026-12-08) – Ordo 1\.0\.5: \*\*Ordo 1\.0\.5\*\* – a careful round: every area walked on real devices, the faults found fixed\.
- [v1\.0\.4](https://github.com/BEKO2210/ordo/releases/tag/v1.0.4) (2026-12-06) – Ordo 1\.0\.4: \*\*Ordo 1\.0\.4\*\* – audiobooks, video and more protection\.
- [v1\.0\.3](https://github.com/BEKO2210/ordo/releases/tag/v1.0.3) (2026-12-04) – Ordo 1\.0\.3: \*\*Ordo 1\.0\.3\*\* – three wishes from the community \(\#264, \#241, \#230\)\.
- [v1\.0\.2](https://github.com/BEKO2210/ordo/releases/tag/v1.0.2) (2026-12-03) – Ordo 1\.0\.2: \*\*Ordo 1\.0\.2\*\* – two wishes from the community \(\#258, \#259\)\.
- [v1\.0\.1](https://github.com/BEKO2210/ordo/releases/tag/v1.0.1) (2026-12-03) – Ordo 1\.0\.1: \*\*Ordo 1\.0\.1\*\* – four wishes from the community \(\#245\), faster lists and deleting from the viewers\.
- [v1\.0\.0](https://github.com/BEKO2210/ordo/releases/tag/v1.0.0) (2026-12-01) – Ordo 1\.0\.0: \*\*Ordo 1\.0\.0 – the first public release\.\*\* Google approved Ordo for production on 1 December 2026\.
- [v0\.19\.3](https://github.com/BEKO2210/ordo/releases/tag/v0.19.3) (2026-11-28) – Ordo 0\.19\.3: \*\*Test build 0\.19\.3\*\* \(in Play closed testing\)
- [v0\.19\.2](https://github.com/BEKO2210/ordo/releases/tag/v0.19.2) (2026-11-28) – Ordo 0\.19\.2: \*\*Test build 0\.19\.2\*\* \(in Play closed testing\)
- [v0\.19\.1](https://github.com/BEKO2210/ordo/releases/tag/v0.19.1) (2026-11-27) – Ordo 0\.19\.1: \*\*Test build 0\.19\.1\*\* \(in Play closed testing\)
- [v0\.19\.0](https://github.com/BEKO2210/ordo/releases/tag/v0.19.0) (2026-11-26) – Ordo 0\.19\.0 – release candidate for 1\.0: \*\*Release candidate for Ordo 1\.0\*\* \(in Play closed testing\)
- [v0\.18\.3](https://github.com/BEKO2210/ordo/releases/tag/v0.18.3) (2026-11-25) – Ordo 0\.18\.3: \*\*Test build 0\.18\.3\*\* \(in Play closed testing\) – smoother and safer
- [v0\.18\.2](https://github.com/BEKO2210/ordo/releases/tag/v0.18.2) (2026-11-23) – Ordo 0\.18\.2: \*\*Test build 0\.18\.2\*\* \(in Play closed testing\) – reliability update
- [v0\.18\.1](https://github.com/BEKO2210/ordo/releases/tag/v0.18.1) (2026-11-22) – Ordo 0\.18\.1: \*\*Test build 0\.18\.1\*\* \(in Play closed testing\) – stability update before 1\.0\.0
- [v0\.18\.0](https://github.com/BEKO2210/ordo/releases/tag/v0.18.0) (2026-11-21) – Ordo 0\.18\.0: \*\*Test build 0\.18\.0\*\* \(in Play closed testing\)
- [v0\.17\.0](https://github.com/BEKO2210/ordo/releases/tag/v0.17.0) (2026-11-21) – Ordo 0\.17\.0: \*\*Test build 0\.17\.0\*\* \(in Play closed testing\)
- [v0\.16\.1](https://github.com/BEKO2210/ordo/releases/tag/v0.16.1) (2026-11-20) – Ordo 0\.16\.1: \*\*Fix release 0\.16\.1\*\* \(in Play closed testing\)
- [v0\.16\.0](https://github.com/BEKO2210/ordo/releases/tag/v0.16.0) (2026-11-20) – Ordo 0\.16\.0: \*\*Test build 0\.16\.0\*\* \(in Play closed testing\)
- [v0\.15\.0](https://github.com/BEKO2210/ordo/releases/tag/v0.15.0) (2026-11-19) – Ordo 0\.15\.0: \*\*Test build 0\.15\.0\*\* \(in Play closed testing\)
- [v0\.14\.4](https://github.com/BEKO2210/ordo/releases/tag/v0.14.4) (2026-11-19) – Ordo 0\.14\.4: \*\*Test build 0\.14\.4\*\* \(in Play closed testing\)
- [v0\.14\.2](https://github.com/BEKO2210/ordo/releases/tag/v0.14.2) (2026-11-18) – Ordo 0\.14\.2: \*\*Test build 0\.14\.2\*\* \(also in Play closed testing\)
- [v0\.14\.1](https://github.com/BEKO2210/ordo/releases/tag/v0.14.1) (2026-11-18) – Ordo 0\.14\.1: \*\*Test build 0\.14\.1\*\*
- [v0\.14\.0](https://github.com/BEKO2210/ordo/releases/tag/v0.14.0) (2026-11-18) – Ordo 0\.14\.0: \*\*Test build 0\.14\.0\*\* \(in Play closed testing\)
- [v0\.13\.3](https://github.com/BEKO2210/ordo/releases/tag/v0.13.3) (2026-11-17) – Ordo 0\.13\.3: \*\*Test build 0\.13\.3\*\*
- [v0\.13\.2](https://github.com/BEKO2210/ordo/releases/tag/v0.13.2) (2026-11-17) – Ordo 0\.13\.2: \*\*Test build 0\.13\.2\*\*
- [v0\.13\.1](https://github.com/BEKO2210/ordo/releases/tag/v0.13.1) (2026-11-17) – Ordo 0\.13\.1: Testversion – installiert sich über 0\.13\.0 und 0\.12\.0 \(APK aus GitHub\)\.
- [v0\.13\.0](https://github.com/BEKO2210/ordo/releases/tag/v0.13.0) (2026-11-17) – Ordo 0\.13\.0: Testversion – installiert sich über 0\.12\.0 \(APK aus GitHub\)\. Dieselbe Version geht in den geschlossenen Test auf Google Play\.
- [v0\.12\.0](https://github.com/BEKO2210/ordo/releases/tag/v0.12.0) (2026-11-16) – Ordo 0\.12\.0: Testversion – installiert sich über 0\.11\.1 \(APK aus GitHub\)\. Dieselbe Version liegt im geschlossenen Test auf Google Play\.
- [v0\.11\.1](https://github.com/BEKO2210/ordo/releases/tag/v0.11.1) (2026-11-16) – Ordo 0\.11\.1: Testversion – installiert sich über 0\.11\.0 \(APK aus GitHub\)\. Dieselbe Version liegt im geschlossenen Test auf Google Play\.
- [v0\.11\.0](https://github.com/BEKO2210/ordo/releases/tag/v0.11.0) (2026-11-16) – Ordo 0\.11\.0: Testversion – installiert sich über 0\.10\.0 \(APK aus GitHub\)\. Dieselbe Version liegt im geschlossenen Test auf Google Play\.
- [v0\.10\.0](https://github.com/BEKO2210/ordo/releases/tag/v0.10.0) (2026-11-16) – Ordo 0\.10\.0: Testversion – installiert sich über 0\.9\.1 \(APK aus GitHub\)\. Dieselbe Version geht automatisch in den geschlossenen Test auf Google Play\.
- [v0\.9\.1](https://github.com/BEKO2210/ordo/releases/tag/v0.9.1) (2026-11-16) – Ordo 0\.9\.1: Testversion – installiert sich über 0\.9\.0 \(APK aus GitHub\)\. Dieselbe Version geht automatisch in den geschlossenen Test auf Google Play\.
- [v0\.9\.0](https://github.com/BEKO2210/ordo/releases/tag/v0.9.0) (2026-11-16) – Ordo 0\.9\.0: Testversion – installiert sich über 0\.8\.1\. Dieselbe Version geht automatisch in den geschlossenen Test auf Google Play\.
- [play\-review\-videos](https://github.com/BEKO2210/ordo/releases/tag/play-review-videos) (2026-11-15) – Play review videos: Screen recordings for the Google Play permission declarations \(demo data\)\.
- [v0\.8\.1](https://github.com/BEKO2210/ordo/releases/tag/v0.8.1) (2026-11-15) – Ordo 0\.8\.1: Testversion – installiert sich über 0\.8\.0\. Dieselbe Version liegt im geschlossenen Test auf Google Play \(versionCode 18\)\.
- [v0\.8\.0](https://github.com/BEKO2210/ordo/releases/tag/v0.8.0) (2026-11-15) – Ordo 0\.8\.0: Testversion – installiert sich über 0\.7\.1\.
- [v0\.7\.1](https://github.com/BEKO2210/ordo/releases/tag/v0.7.1) (2026-11-15) – Ordo 0\.7\.1: Testversion – installiert sich über 0\.7\.0\.
- [v0\.7\.0](https://github.com/BEKO2210/ordo/releases/tag/v0.7.0) (2026-11-15) – Ordo 0\.7\.0: Testversion – installiert sich über 0\.6\.0\.
- [v0\.6\.0](https://github.com/BEKO2210/ordo/releases/tag/v0.6.0) (2026-11-15) – Ordo 0\.6\.0: Testversion – installiert sich über 0\.5\.0\.
- [v0\.5\.0](https://github.com/BEKO2210/ordo/releases/tag/v0.5.0) (2026-11-15) – Ordo 0\.5\.0 – neue Startseite mit Seitenmenü: Testversion – installiert sich über 0\.4\.3\.
- [v0\.4\.3](https://github.com/BEKO2210/ordo/releases/tag/v0.4.3) (2026-11-15) – Ordo 0\.4\.3: Testversion – installiert sich über 0\.4\.2\.
- [v0\.4\.2](https://github.com/BEKO2210/ordo/releases/tag/v0.4.2) (2026-11-15) – Ordo 0\.4\.2: Testversion \(Release\-Konfiguration, mit Test\-Schlüssel signiert\) – installiert sich über 0\.4\.1\.
- [v0\.4\.1](https://github.com/BEKO2210/ordo/releases/tag/v0.4.1) (2026-11-15) – Ordo 0\.4\.1: Testversion \(Release\-Konfiguration, mit Test\-Schlüssel signiert\) – installiert sich über 0\.4\.0\.
- [v0\.4\.0](https://github.com/BEKO2210/ordo/releases/tag/v0.4.0) (2026-11-15) – Ordo 0\.4\.0 – Analyse neu: Testversion \(Release\-Konfiguration, mit Test\-Schlüssel signiert\) – installiert sich über 0\.3\.4\.
- [v0\.3\.4](https://github.com/BEKO2210/ordo/releases/tag/v0.3.4) (2026-11-15) – Ordo 0\.3\.4: Testversion \(Release\-Konfiguration, mit Test\-Schlüssel signiert\) – installiert sich über 0\.3\.3\.
- [v0\.3\.3](https://github.com/BEKO2210/ordo/releases/tag/v0.3.3) (2026-11-15) – Ordo 0\.3\.3: Testversion \(Release\-Konfiguration, mit Test\-Schlüssel signiert\) – installiert sich über 0\.3\.2\.
- [v0\.3\.2](https://github.com/BEKO2210/ordo/releases/tag/v0.3.2) (2026-11-15) – Ordo 0\.3\.2: Testversion \(Release\-Konfiguration, mit Test\-Schlüssel signiert\) – installiert sich über 0\.3\.1\.
- [v0\.3\.1](https://github.com/BEKO2210/ordo/releases/tag/v0.3.1) (2026-11-15) – Ordo 0\.3\.1: Testversion \(Release\-Konfiguration, mit Test\-Schlüssel signiert\) – installiert sich über 0\.3\.0\.
- [v0\.3\.0](https://github.com/BEKO2210/ordo/releases/tag/v0.3.0) (2026-11-14) – Ordo 0\.3\.0: Testversion \(Release\-Konfiguration, mit Test\-Schlüssel signiert\) – installiert sich über 0\.2\.0 Beta 3\.
- [v0\.2\.0\-beta3](https://github.com/BEKO2210/ordo/releases/tag/v0.2.0-beta3) (2026-11-14) – Ordo 0\.2\.0 Beta 3 – Premium\-Feinschliff: Release\-Konfiguration \(R8, nicht debugbar\), mit Test\-Schlüssel signiert – installiert sich über Beta 2\.
- [v0\.2\.0\-beta2](https://github.com/BEKO2210/ordo/releases/tag/v0.2.0-beta2) (2026-11-14) – Ordo 0\.2\.0 Beta 2 – Einstellungen, Farben, Turbo: Release\-Konfiguration \(R8, nicht debugbar\), mit Test\-Schlüssel signiert – installiert sich über Beta 1\.
- [v0\.2\.0\-beta1](https://github.com/BEKO2210/ordo/releases/tag/v0.2.0-beta1) (2026-11-14) – Ordo 0\.2\.0 Beta 1: Release\-Konfiguration \(R8, nicht debugbar\), mit Test\-Schlüssel signiert – installiert sich über frühere Testversionen\.
- [v0\.1\.0\-test5](https://github.com/BEKO2210/ordo/releases/tag/v0.1.0-test5) (2026-11-14) – Ordo 0\.1\.0 Test 5 – KI auf dem Gerät, geprüft: Testbuild \(Debug\-Signatur\) von 4b1e7399\. Ersetzt Test 4\.
- [v0\.1\.0\-test4](https://github.com/BEKO2210/ordo/releases/tag/v0.1.0-test4) (2026-11-14) – Ordo 0\.1\.0 Test 4 – KI auf dem Gerät: Testbuild \(Debug\-Signatur\) von 5cae5386\.
- [v0\.1\.0\-test3](https://github.com/BEKO2210/ordo/releases/tag/v0.1.0-test3) (2026-11-14) – Ordo 0\.1\.0 Test 3: Test build \(debug\)\. Search field stays pinned on the home screen; one loading animation everywhere\. Installs over Test 2\.
- [v0\.1\.0\-test2](https://github.com/BEKO2210/ordo/releases/tag/v0.1.0-test2) (2026-11-14) – Ordo 0\.1\.0 test 2: Test build from \`02863112\`\. Not the Play Store version\.
- [v0\.1\.0\-test1](https://github.com/BEKO2210/ordo/releases/tag/v0.1.0-test1) (2026-11-14) – Ordo 0\.1\.0 – test build 1: Test build from \`dba90a63\`\. Not the Play Store version\.

## Änderungen seit v1\.1\.3

- [\#433 Website: history 1\.1\.3](https://github.com/BEKO2210/ordo/pull/433)

## Testabdeckung auf dem Weg zu 2.0

**9 von 11 Paketen bei ≥ 80 %.** Die Werte sind die Mindestgrenzen aus `utils/coverage-check.py`; das Ziel für 2.0 liegt überall bei 100 %.

| Paket | Mindestgrenze | Ziel 2.0 |
| --- | ---: | ---: |
| `ai` | 86 % | 100 % |
| `backup` | 89 % | 100 % |
| `documents` | 91 % | 100 % |
| `filejob` | 81 % | 100 % |
| `launcher` | 97 % | 100 % |
| `player` | 82 % | 100 % |
| `provider/archive` | 91 % | 100 % |
| `provider/common` | 78 % | 100 % |
| `trash` | 85 % | 100 % |
| `vault` | 88 % | 100 % |
| `viewer` | 75 % | 100 % |

## Noch nicht geplant

- [\#299 Launch: F\-Droid submission and awesome lists](https://github.com/BEKO2210/ordo/issues/299) · offen
