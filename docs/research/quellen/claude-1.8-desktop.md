# 1.8 Ordo Desktop – Recherche

Stand: 2026-12-11. Nur gelesen: das Repo `nightly-src` wurde nicht verändert. Jede Aussage hat eine Quelle (URL, im Lauf abgerufen). Nicht belegte Punkte sind als „nicht belegt“ markiert. Größenangaben aus Blogs sind Drittquellen und widersprechen sich; sie dienen nur der Vorauswahl, Messung ist Pflicht.

## 0. Zusammenfassung

- **Empfohlene Technik: Compose Multiplatform (Desktop), mit zweiwöchigem Spike gegen Tauri.** Begründung: Ordo ist Kotlin und Compose, Compose Multiplatform ist Apache-2.0, zielt auf Windows, macOS und Linux und teilt Code mit der Android-App ([Repo](https://github.com/JetBrains/compose-multiplatform), [Compose-Seite](https://github.com/JetBrains/compose-multiplatform)). Offen ist der Update-Weg: Velopack unterstützt laut Projektseite C#, C++, JS, Rust, nicht die JVM ([Velopack](https://github.com/velopack/velopack)). Größe der JVM-Laufzeit: nicht belegt, messen.
- **Tauri** (Apache-2.0) ist die Alternative, wenn Größe und Speicher den Ausschlag geben. Der Updater verlangt immer ein eigenes Signaturschlüsselpaar ([Tauri-Updater](https://v2.tauri.app/plugin/updater/)). Die Größenangaben aus Blogs liegen weit auseinander (8,6 MiB gegen 244 MiB laut einem Team-Vergleich, 57 MB gegen 323 MB laut Better Stack), deshalb messen ([DEV-Bericht](https://dev.to/gethopp/tauri-vs-electron-performance-bundle-size-and-the-real-trade-offs-1el4), [Better Stack](https://betterstack.com/community/guides/scaling-nodejs/tauri-vs-electron-vs-deno-vs-electrobun.md)).
- **Electron** (MIT) hat den breitesten Update-Weg (`electron-updater`: macOS, Windows NSIS, Linux AppImage, rpm, deb) ([electron-builder](https://github.com/electron-userland/electron-builder/blob/master/packages/electron-updater/README.md)). Es wird aber als das größte Laufzeit-Paket genannt. Nicht gewählt, solange Compose oder Tauri den Spike bestehen.
- **Live-Bildschirm vom Handy: MediaProjection, nicht scrcpy.** MediaProjection verlangt Zustimmung pro Sitzung, läuft als Vordergrunddienst und zeigt in Android 15 QPR1 einen Statuschip; die Sitzung endet beim Sperren des Bildschirms ([Android-Doku](https://developer.android.com/media/grow/media-projection), [FGS-Typen](https://developer.android.com/develop/background-work/services/fgs/service-types)). scrcpy braucht USB-Debugging oder ADB über TCP/IP und ist daher nur als Power-Modus denkbar ([scrcpy](https://github.com/Genymobile/scrcpy)).
- **Transport des Streams: WebRTC** (BSD-3-Clause laut Repo-Lizenz, [webrtc-sdk](https://github.com/webrtc-sdk/webrtc)). Latenz nicht belegt: messen.
- **Zwischenablage ist Android-seitig stark eingeschränkt.** Ab Android 10 darf eine Hintergrund-App die Zwischenablage nicht lesen, außer sie ist Standard-IME oder hat den Fokus ([Android 10](https://developer.android.com/about/versions/10/privacy/changes)). Sync Handy→Desktop geht nur bei Nutzeraktion.
- **Signierung:** Apple-Entwicklerkonto 99 $ pro Jahr ([Apple](https://developer.apple.com/programs/)). Windows: Azure Artifact Signing, Preise auf der Seite nicht lesbar ([Azure](https://azure.microsoft.com/en-us/pricing/details/artifact-signing/)). Kosten pro Jahr für Windows bleiben offen.
- **Desktop als MCP-Server und Proxy:** Der Desktop bietet denselben Dienst über Streamable HTTP auf localhost und einen stdio-Proxy für Agenten, die nur stdio sprechen. Das ist belegt über die Dokumentation von Claude Code, Codex und Gemini CLI (siehe 1.7).

## 1. Ausgangslage

- `VISION.md` (Quelle `docs/VISION.md`): 1.8.0 „Ordo Desktop“: Programm für Windows (.exe), Linux und macOS, Dateien verwalten, Handy live sehen, über die Bridge.
- Die Bridge (1.7) ist Voraussetzung. Alle Schreibaktionen gehen über dieselben Bestätigungen am Handy (VISION, Regel 3).

## 2. Vergleichbare Produkte

| Produkt | Plattform | Ansatz | Lizenz (belegt) | Lehre für Ordo |
|---|---|---|---|---|
| Phone Link (Microsoft) | Windows, Android | Microsoft-App auf dem Handy | proprietär | Spiegelung laut Suchtreffer nur für ausgewählte Samsung- und Oppo-Geräte, Android 9 oder höher. Nicht belegt, weil nur Suchtreffer gelesen ([Microsoft-Suche](https://support.microsoft.com/en-us/windows/apps/mobileapps/use-apps-from-your-android-device-on-your-pc)). |
| KDE Connect | Android, Linux, Windows, macOS | Eigenes Protokoll | Android-App GPL-2.0 laut GitHub-API; Desktop-Lizenz nicht erkennbar | Funktionen laut Website: Dateien, Benachrichtigungen, Fernsteuerung, Befehle. Zwischenablage-Sync nicht genannt. Verschlüsselung nicht beschrieben ([KDE Connect](https://kdeconnect.kde.org/features/)). |
| LocalSend | Android, Desktop, Web | HTTPS mit Zertifikats-Fingerabdruck, UDP-Multicast auf 224.0.0.167:53317 | App Apache-2.0 (103 234 Sterne); Protokoll-Repo ohne Lizenzeintrag | Gute Vorlage für Erkennung und Kopplung. Das Protokoll sieht unverschlüsselten HTTP-Download vor, das sollte Ordo nicht übernehmen ([Protokoll](https://github.com/localsend/protocol)). |
| scrcpy | Desktop mit Android via ADB | Spiegelung über ADB | Apache-2.0 (157 069 Sterne) | Niedrige Latenz nach Angabe des Projekts (35–70 ms, nicht gemessen). Codecs H.264 (Standard), H.265, AV1, VP8, VP9. Standard-Bitrate 8 Mbit/s. Braucht USB-Debugging ([README](https://github.com/Genymobile/scrcpy)). |
| Moonlight / Sunshine | PC→Handy (umgekehrte Richtung) | Spiel-Streaming | GPL-3.0 (beide, 7 766 bzw. 44 681 Sterne) | Referenz für Latenz und Hardware-Decoder. Umgekehrte Richtung. GPL-3.0 ist kompatibel ([Moonlight](https://github.com/moonlight-stream/moonlight-android), [Sunshine](https://github.com/LizardByte/Sunshine)). |
| RustDesk | PC | Fernsteuerung | AGPL-3.0 (134 497 Sterne) | Nur Referenz. AGPL verlangt bei Netzwerkdiensten die Herausgabe des Quelltexts; Code nicht ohne Prüfung übernehmen ([RustDesk](https://github.com/rustdesk/rustdesk)). |
| Syncthing | alle | Eigenes Protokoll | MPL-2.0 | Kein Bezug zum Stream. Nur Gegenbeispiel für Sync. |

Nicht untersucht (Lücke): Samsung Flow, AirDroid, Apple Continuity, Pushbullet.

## 3. Live-Bildschirm des Handys

### 3.1 Die zwei Wege

| Kriterium | MediaProjection (Handy-Seite) | scrcpy-Ansatz (ADB) |
|---|---|---|
| Zustimmung | pro Sitzung per Systemdialog; ein Token nur für einen `createVirtualDisplay()`-Aufruf ([Android-Doku](https://developer.android.com/media/grow/media-projection)) | Einmal USB-Debugging aktivieren, dann keine Zustimmung ([scrcpy](https://github.com/Genymobile/scrcpy)) |
| Vordergrunddienst | Typ `mediaProjection`, Berechtigung `FOREGROUND_SERVICE_MEDIA_PROJECTION`, Start nach Zustimmung ([FGS-Typen](https://developer.android.com/develop/background-work/services/fgs/service-types)) | Entfällt |
| Sichtbarkeit | Statuschip ab Android 15 QPR1, Sitzung endet beim Sperren ([Android-Doku](https://developer.android.com/media/grow/media-projection)) | Keine Anzeige auf dem Gerät |
| Zugriff auf Bildschirm ohne Zustimmung | Nicht möglich. Ab Android 10 sind `READ_FRAME_BUFFER` und `CAPTURE_VIDEO_OUTPUT` nur für System-Apps ([Android 10](https://developer.android.com/about/versions/10/privacy/changes)). | Möglich, weil ADB-Shell-Rechte genutzt werden |
| Play-Konformität | Ja, mit Zustimmung und Anzeige | Nein als Funktion der Ordo-App. Der Desktop-Teil kann es als Power-Modus anbieten, wenn der Nutzer USB-Debugging aktiviert. |
| Codecs | nicht belegt, bei MediaCodec zu prüfen | H.264, H.265, AV1 ([README](https://github.com/Genymobile/scrcpy)) |

**Entscheidung:** MediaProjection ist der Standardweg. scrcpy-Modus nur als optionaler Power-Modus, der eigene Quellen-Prüfung verlangt (Apache-2.0 erlaubt die Nutzung).

### 3.2 Einschränkungen

- **FLAG_SECURE:** Laut Play-Richtlinie dürfen geschützte Inhalte nicht aus dem Gerät übertragen oder gespeichert werden. Die Ausnahme gilt nur für Barrierefreiheits-Werkzeuge ([Play-Richtlinie](https://support.google.com/googleplay/android-developer/answer/9888379)). Der Stream muss geschützte Fenster daher schwärzen oder abbrechen. Das ist eine Play-Frage, bei der ein Richtlinien-Check nötig ist.
- **Android 14 und höher:** Der Nutzer kann statt des ganzen Bildschirms auch nur eine einzelne App-Fläche freigeben. Die Größe der Aufnahme ändert sich dann mit dem Fenster ([Android-Doku](https://developer.android.com/media/grow/media-projection)). Ordo muss beide Fälle abdecken.
- **Dauer:** Keine Obergrenze belegt. Der Stopp durch den Nutzer muss als Rückruf `onStop()` behandelt werden ([Android-Doku](https://developer.android.com/media/grow/media-projection)).

### 3.3 Transport und Latenz

- WebRTC bringt Überlastkontrolle, UDP und Hardware-Codecs mit. Lizenz BSD-3-Clause ([webrtc-sdk](https://github.com/webrtc-sdk/webrtc)). Die Teile für Android und Desktop müssen separat geprüft werden (nicht belegt).
- Latenz-Ziel (Vorschlag, keine Quelle): unter 150 ms Glas-zu-Glas im LAN. Messmethode: Stoppuhr im Bild, Kamera auf Bildschirm und Uhr, Auswertung von Videoframes.

## 4. Drag & Drop, Zwischenablage, Benachrichtigungen

- **Drag & Drop Desktop→Handy:** Dateien werden über die Bridge hochgeladen. Jeder Stapel braucht eine Bestätigung am Handy (VISION Regel 3). Die Android-Seite (SAF, Content-URIs) ist **nicht untersucht**.
- **Zwischenablage:**
  - Handy→Desktop: Ordo darf nur bei Nutzeraktion lesen (Fokus oder Standard-IME) ([Android 10](https://developer.android.com/about/versions/10/privacy/changes)). Ein Knopf „Auf den PC kopieren“ in Ordo erfüllt das.
  - Desktop→Handy: Ordo kann das Ergebnis nur in die eigene App schreiben, nicht in fremde Apps. Ein Feld „Einfügen“ in Ordo reicht.
  - KDE Connect nennt keine Zwischenablage auf seiner Funktionsseite ([KDE Connect](https://kdeconnect.kde.org/features/)). Dort gibt es keine Vorlage.
- **Benachrichtigungen:** Eine Weitergabe der Handy-Benachrichtigungen braucht einen Benachrichtigungs-Dienst. Richtlinie und Umsetzung **nicht untersucht**. Vor Umsetzung recherchieren; das ist eine Lücke.
- **Benachrichtigungen des Desktops:** Plattform-Schnittstellen für Windows, macOS, Linux nicht untersucht.

## 5. Technik-Wahl

### 5.1 Vergleich

| Kriterium | Compose Multiplatform | Tauri | Electron | Qt |
|---|---|---|---|---|
| Lizenz | Apache-2.0 ([Repo](https://github.com/JetBrains/compose-multiplatform)) | Apache-2.0 ([Repo](https://github.com/tauri-apps/tauri)) | MIT ([Repo](https://github.com/electron/electron)) | LGPL v3, GPL v3, kommerziell ([Qt](https://www.qt.io/product/features?variant=community)) |
| GPL-3.0-Verträglichkeit | Apache-2.0 laut GNU kompatibel mit GPLv3 ([GNU](https://www.gnu.org/licenses/license-list.html)) | wie links | MIT laut GNU kompatibel mit GPL | LGPL v3 laut GNU „compatible with GPLv3“ |
| Zielplattformen | Windows, macOS, Linux ([Repo](https://github.com/JetBrains/compose-multiplatform)) | Windows, Linux, macOS, Android, iOS ([Tauri-Updater](https://v2.tauri.app/plugin/updater/)) | Windows, macOS, Linux | alle |
| Größe | nicht belegt, messen | Drittquellen: 8,6 MiB gegen 244 MiB Electron (Team-Test, [DEV](https://dev.to/gethopp/tauri-vs-electron-performance-bundle-size-and-the-real-trade-offs-1el4)); 57 MB gegen 323 MB Electron (Better Stack, [Quelle](https://betterstack.com/community/guides/scaling-nodejs/tauri-vs-electron-vs-deno-vs-electrobun.md)) | Drittquellen wie links, 244–323 MB ([DEV](https://dev.to/gethopp/tauri-vs-electron-performance-bundle-size-and-the-real-trade-offs-1el4), [Better Stack](https://betterstack.com/community/guides/scaling-nodejs/tauri-vs-electron-vs-deno-vs-electrobun.md)) | nicht belegt |
| Update-Weg | Kein belegter, nativer Updater. Velopack unterstützt JVM nicht (C#, C++, JS, Rust) ([Velopack](https://github.com/velopack/velopack)). | Eingebaut, Signaturschlüssel Pflicht ([Tauri-Updater](https://v2.tauri.app/plugin/updater/)) | `electron-updater`: macOS (Squirrel.Mac), Windows (NSIS), Linux (AppImage, rpm, deb) ([electron-builder](https://github.com/electron-userland/electron-builder/blob/master/packages/electron-updater/README.md)) | nicht belegt |
| Sprach-Synergie mit Ordo | Kotlin und Compose wie Android ([Repo](https://github.com/JetBrains/compose-multiplatform)) | Rust und Web-Frontend | JavaScript | C++ |
| Speicher | Drittquelle: 409 MB gegen 172 MB Tauri bei 6 Fenstern (Electron gegen Tauri, Hopp-Test) | Siehe links | Siehe links | nicht belegt |

Die Speicherangaben stammen aus einem Team-Test ([DEV-Bericht](https://dev.to/gethopp/tauri-vs-electron-performance-bundle-size-and-the-real-trade-offs-1el4)) und sind nicht reproduzierbar belegt. Tauris eigene Benchmark-Seite war nicht abrufbar.

### 5.2 Empfehlung

1. **Spike, zwei Wochen, dieselben Funktionen in Compose Desktop und Tauri:** Dateiliste über die Bridge (1.7), Schreiben mit Bestätigung, ein Stream-Prototyp. Messgrößen: installierte Größe, Speicher im Leerlauf und mit Stream, Kaltstart, Update-Test mit Rückrollen, Signier-Pipeline.
2. **Entscheidungsregel:** Compose Multiplatform, wenn die Größe in einem vertretbaren Bereich liegt (Zielwert festlegen, Vorschlag: unter 150 MB installiert) und ein Update-Weg gefunden ist. Sonst Tauri.
3. **Electron** nicht, solange die beiden anderen den Spike bestehen.
4. **Qt** nur, wenn das Team C++ hat. LGPL v3 ist mit GPL-3.0 verträglich, aber das kommerzielle Modell muss geprüft werden.

Begründung Compose: Die Wiederverwendung von Kotlin und Compose spart den größten Teil der Oberfläche; die Lizenz ist eindeutig. Die offenen Punkte (Größe, Updater) sind lösbar, aber nur mit Messung und einem eigenen Updater-Pfad.

## 6. Signierung, Notarisierung, Updates

| Plattform | Pflicht | Kosten (belegt) | Quelle |
|---|---|---|---|
| macOS | Developer ID und Notarisierung für Verteilung außerhalb des Mac App Store | 99 $ pro Jahr laut Apple-Seite (Währung auf der Seite nicht genannt) | [Apple-Programm](https://developer.apple.com/programs/) (Text: „distribute your Mac apps outside the Mac App Store using your Developer ID certificate and Apple's notarization process“) |
| Windows | Code-Signatur für Vertrauen (SmartScreen). Wirkung auf SmartScreen **nicht belegt**. | Azure Artifact Signing: Basic 5 000 Signaturen pro Monat, Premium 100 000; Preise auf der Seite nicht lesbar | [Azure-Preise](https://azure.microsoft.com/en-us/pricing/details/artifact-signing/), [Azure-Überblick](https://learn.microsoft.com/en-us/azure/artifact-signing/overview) |
| Linux | keine OS-Pflicht. Paketsignatur für apt/rpm nicht untersucht. | – | – |
| Auto-Update | Tauri: eigener Signaturschlüssel, nicht abschaltbar ([Tauri-Updater](https://v2.tauri.app/plugin/updater/)). Electron: Signatur für macOS-Update laut Projekt nötig (Doku-Seite war nicht abrufbar, **nicht belegt**). | – | – |

Offene Kosten: Windows-Zertifikat für Compose oder Tauri, Apple-Gebühr fällt jährlich an. Der Notfallplan bei abgelaufenem Schlüssel (Update-Kette) muss in der Phase 0 stehen.

## 7. Erkennung im LAN

- Vorbild LocalSend: UDP-Multicast auf 224.0.0.167, Port 53317, plus HTTP-Rückmeldung, Kopplung über Fingerabdruck und optionale PIN ([Protokoll](https://github.com/localsend/protocol)).
- Android: `NsdManager` für `_ordo._tcp`. Anmelden und Suchen per NSD-API. IANA-Reservierung wird für neue Dienstnamen empfohlen ([NSD](https://developer.android.com/develop/connectivity/wifi/use-nsd)).
- **Android 17:** Ab `targetSdk 37` brauchen NSD und LAN-Zugriff die Berechtigung `ACCESS_LOCAL_NETWORK`. Für die Erkennung gibt es einen System-Auswahldialog (`DiscoveryRequest` mit `FLAG_SHOW_PICKER`), der ohne Berechtigung funktioniert ([Android-Doku](https://developer.android.com/privacy-and-security/local-network-permission)).
- Desktop-Seite (mDNS-Bibliotheken für Windows, macOS, Linux): **nicht untersucht**.
- Entscheidung: Die Erkennung ist nicht zwingend. Die Kopplung kann auch über den QR-Code oder die eingetippte IP-Adresse laufen, die Ordo am Handy anzeigt. mDNS ist Komfort.

## 8. Desktop als MCP-Server und Proxy

- **Streamable HTTP auf localhost** als MCP-Server für Agenten, die HTTP sprechen. Die Spezifikation schreibt Origin-Prüfung vor und empfiehlt localhost-Bindung ([Streamable HTTP](https://modelcontextprotocol.io/specification/2026-07-28/basic/transports/streamable-http)). Die Bindung an localhost passt hier.
- **stdio-Proxy** als eigenes Programm: Agenten mit stdio (Claude Code, Codex, Gemini CLI, siehe 1.7) starten den Proxy. Der Proxy spricht mit dem Handy. Die Spezifikation nennt stdio als Transport, den Clients möglichst unterstützen sollen ([Transports](https://modelcontextprotocol.io/specification/2025-06-18/basic/transports)).
- **Sicherheitsregeln für den Desktop:** Links öffnen ohne Shell (`cmd.exe`, `sh`, PowerShell verboten), nur `http` und `https` zulassen, `javascript:`, `data:`, `file:` ablehnen ([Security Best Practices](https://modelcontextprotocol.io/docs/tutorials/security/security_best_practices)). Eine Web-Oberfläche des Desktops braucht eine CSP (`script-src 'self'`, Empfehlung in derselben Quelle).
- **Token-Speicher am Desktop:** Schlüsselbund je Betriebssystem. Die Umsetzung ist **nicht belegt**; für jede Plattform recherchieren.

## 9. Bedrohungsmodell Desktop

| Bedrohung | Maßnahme |
|---|---|
| Lokale Schadsoftware liest Token | Token im Schlüsselbund, kurze Lebensdauer, Widerruf am Handy |
| Webseite steuert localhost-MCP (DNS-Rebinding) | Origin- und Host-Prüfung; Ablehnung unbekannter Origin mit `403` ([Spec](https://modelcontextprotocol.io/specification/2026-07-28/basic/transports/streamable-http)) |
| Angreifer manipuliert Update | Signatur der Pakete, Prüfung vor Installation, Rollback-Test. Tauri erzwingt eigene Signatur, Electron/Compose nach Spike festlegen. |
| XSS in der Desktop-Oberfläche | CSP, keine Ausführung von Dateiinhalt, Ausgaben escapen |
| Stream zeigt Privates auf dem PC | Stream nur mit Freigabe am Handy, Anzeige am PC und am Handy, FLAG_SECURE-Schutz, Abbruch beim Sperren |
| Zwischenablage-Diebstahl | Keine Hintergrund-Lesung auf Android (Plattformgrenze) |
| Drag & Drop mit fremden Dateien | Bestätigung am Handy für jede Übertragung, Größenlimit |

## 10. Phasen mit prüfbaren Zielen

Zahlen mit (Vorschlag) sind keine Quellenangaben.

**Phase 0 – Spike und Entscheidung (2 Wochen)**
- Compose Desktop und Tauri, identische Demo (Dateiliste über Bridge, Schreiben mit Bestätigung).
- Prüfung: Messtabelle mit Größe, Speicher, Kaltstart für Windows, macOS, Linux. Entscheidung im ADR.

**Phase 1 – Dateiverwaltung über die Bridge (read-only)**
- Kopplung, Liste, Vorschau, Suche. Prüfung: Kopplung funktioniert auf allen drei Systemen (Handbuchtest); Origin- und Pfad-Tests aus 1.7 laufen gegen den Client.

**Phase 2 – Schreiben und Drag & Drop mit Bestätigung**
- Prüfung: Jede Übertragung ohne Freigabe am Handy wird abgelehnt (Test). Hash-Bindung wie in 1.7.

**Phase 3 – Live-Bildschirm (MediaProjection + WebRTC)**
- Prototyp, Messung der Latenz nach der Stoppuhrmethode (3.3).
- Prüfung: Glas-zu-Glas-Latenz p95 unter dem Ziel (Vorschlag 150 ms im LAN); FLAG_SECURE-Test; Sperr-Test.
- Optionaler scrcpy-Power-Modus, nur mit Quellenprüfung.

**Phase 4 – Zwischenablage, Benachrichtigungen**
- Zuerst recherchieren (Lücke, siehe 4). Keine Umsetzung ohne Richtlinien-Prüfung.

**Phase 5 – Signierung, Updates, Veröffentlichung**
- Signaturen für macOS (Notarisierung) und Windows, Update-Test mit Rückrollen, Installer-Test auf sauberen VMs.
- Prüfung: Update von Version n auf n+1 und Rückrollen auf n, ohne Datenverlust.

## 11. Tests

**Sicherheit**
- Origin/Host-Tests, Token-Diebstahl-Simulation, URL-Öffnen ohne Shell, Schema-Prüfung (`javascript:`, `file:`), CSP-Test im Web-Teil.
- Update-Tests: Manipulierte Paketsignatur wird abgelehnt; Rollback-Pfad.
- Stream-Tests: geschützte Fenster sind schwarz, Stopp beim Sperren, Stopp durch Statuschip.

**Fuzzing**
- Protokoll-Client und Proxy: Jazzer (Apache-2.0) für JVM-Teile; für Tauri/Rust cargo-fuzz (Lizenz nach Wahl, nicht geprüft).
- Dateinamen, Metadaten und Pfade aus dem Handy als Fuzz-Eingaben.

**Latenz und Leistung**
- Stream: Glas-zu-Glas-Messung, Auflösung 1080p und 720p, Bitrate 2, 8 Mbit/s (Vorschlag, scrcpy-Standard als Referenz).
- Speicher und CPU über 30 Minuten Stream. Grenzwerte festlegen, sobald der Spike läuft.

**Kompatibilität**
- Windows 11, macOS (aktuelle und eine ältere Version), Ubuntu LTS. Handy: mindestens ein Gerät je Android-Version ab minSdk 24.

## 12. Offene Punkte (ehrlich)

- Größe und Speicher von Compose Desktop: nicht belegt.
- Update-Weg für Compose Desktop: nicht belegt.
- Codec-Unterstützung in MediaCodec und Latenz auf realen Geräten: nicht belegt.
- Benachrichtigungs-Zugriff, Zwischenablage am Desktop, Windows-Signatur-Wirkung auf SmartScreen, Linux-Paketsignaturen: nicht untersucht.
- Samsung Flow, AirDroid, Apple Continuity: nicht untersucht.
- Phone Link: Mirroring-Anforderungen nur aus Suchtreffern.

## Quellen (Auswahl, im Lauf abgerufen)

- Android: [MediaProjection](https://developer.android.com/media/grow/media-projection), [FGS-Typen](https://developer.android.com/develop/background-work/services/fgs/service-types), [Android 10 Privacy](https://developer.android.com/about/versions/10/privacy/changes), [Local Network](https://developer.android.com/privacy-and-security/local-network-permission), [NSD](https://developer.android.com/develop/connectivity/wifi/use-nsd)
- Play: [FLAG_SECURE-Abschnitt](https://support.google.com/googleplay/android-developer/answer/9888379)
- Frameworks: [Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform), [Tauri](https://github.com/tauri-apps/tauri), [Tauri-Updater](https://v2.tauri.app/plugin/updater/), [Electron](https://github.com/electron/electron), [electron-builder](https://github.com/electron-userland/electron-builder), [Velopack](https://github.com/velopack/velopack), [Qt-Lizenzen](https://www.qt.io/product/features?variant=community), [GNU-Lizenzliste](https://www.gnu.org/licenses/license-list.html)
- Größenvergleiche (Drittquellen): [DEV-Bericht](https://dev.to/gethopp/tauri-vs-electron-performance-bundle-size-and-the-real-trade-offs-1el4), [Better Stack](https://betterstack.com/community/guides/scaling-nodejs/tauri-vs-electron-vs-deno-vs-electrobun.md)
- Signierung: [Apple-Programm](https://developer.apple.com/programs/), [Azure-Preise](https://azure.microsoft.com/en-us/pricing/details/artifact-signing/), [Azure-Überblick](https://learn.microsoft.com/en-us/azure/artifact-signing/overview)
- Streaming und Konkurrenz: [scrcpy](https://github.com/Genymobile/scrcpy), [webrtc-sdk](https://github.com/webrtc-sdk/webrtc), [Moonlight](https://github.com/moonlight-stream/moonlight-android), [Sunshine](https://github.com/LizardByte/Sunshine), [RustDesk](https://github.com/rustdesk/rustdesk), [KDE Connect](https://kdeconnect.kde.org/features/), [LocalSend](https://github.com/localsend/localsend), [LocalSend-Protokoll](https://github.com/localsend/protocol), [Syncthing](https://github.com/Syncthing/syncthing), [Microsoft Phone Link](https://support.microsoft.com/en-us/windows/apps/mobileapps/use-apps-from-your-android-device-on-your-pc)
- MCP: [Streamable HTTP](https://modelcontextprotocol.io/specification/2026-07-28/basic/transports/streamable-http), [Transports 2025-06-18](https://modelcontextprotocol.io/specification/2025-06-18/basic/transports), [Security Best Practices](https://modelcontextprotocol.io/docs/tutorials/security/security_best_practices)
