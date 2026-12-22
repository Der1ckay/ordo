# Ordo 1.6 – Browser: Recherche

Stand: 2026-12-11. Nur Primärquellen (GitHub- und HF-API, Maven, developer.android.com, Mozilla- und Hersteller-Seiten), Ausnahmen sind markiert.

Markierungen:
- **(Suchtreffer)** = Aussage nur aus Suchergebnis-Ausschnitt, Seite nicht selbst abgerufen.
- **(Sekundär)** = Drittquelle.
- **nicht belegt** = nicht gefunden oder nicht messbar.

## 0. Auftrag und Ausgangslage

- Ziel laut Vision: „Privat, Tracker- und Werbeblocker, Lesemodus, Downloads direkt in Ordo, Medien in Ordos eigenen Betrachtern“ (`docs/VISION.md`, Zeile 26).
- Repo : `INTERNET` ist bereits im Manifest (`app/src/main/AndroidManifest.xml`, Zeile 24). Kein Browser-Code im Repo (Suche nach „browser“/„webview“ im Quellbaum liefert nur Dialoge, keinen Browser).
- Ordo ist laut Roadmap seit 1.0.0 (01.12.2026) bei Google Play in Produktion (`docs/ROADMAP.md`, Veröffentlichungsliste). Ein Browser wäre also ein Zusatz zu einer bestehenden Store-App.
- Play-Pflicht seit 2027: 16-KB-Seiten für native Bibliotheken. Quelle: `docs/PLAY-BERECHTIGUNGEN.md`, Zeile 376. Das betrifft eine GeckoView-Einbindung direkt.

## 1. a) Marktführer: Funktionsinventar

### Brave (Android)

- **Shields** (Werbe- und Trackerblocker) standardmäßig an; Steuerung über das Löwen-Symbol in der Adressleiste; „Block Elements“ entfernt Elemente pro Seite. Quellen: https://brave.com/features/ (**Suchtreffer**), https://brave.com/whats-new/android/ (**Suchtreffer**).
- **Privat-Tabs**: Shields bleiben im Privatmodus aktiv (Suchtreffer, brave.com/features).
- **Lesemodus** („Speedreader“) laut Brave-Seite; eine Tipps-Seite beschreibt einen Weg über `chrome://flags` (vermutlich veraltet). Quelle: https://brave.com/tips-and-tricks-for-brave-on-your-phone/ (**Suchtreffer**).
- **Tor:** widersprüchlich, im Android-Markt nicht bestätigt. Quelle: Reviewers Guide (https://brave.com/press/1.0-REVIEWERS-GUIDE.pdf, **Suchtreffer**) nennt „Desktop only“ für Tor-Fenster. Nicht belegt für Android.

### Firefox Focus (Android)

- Automatisches Blocken von Werbung und Trackern für die gesamte Sitzung; Schaltfläche „Löschen“ löscht die Sitzung; Total Cookie Protection standardmäßig an; einzelne Schutzfunktionen einstellbar. Quellen: https://support.mozilla.org/kb/what-firefox-focus-android (**Suchtreffer**), https://www.mozilla.org/en-US/firefox/focus/ (**Suchtreffer**).
- Die Angaben zum Umfang des Löschens unterscheiden sich je Mozilla-Seite (Verlauf, Passwörter, Cookies; teils Lesezeichen). Nicht eindeutig.
- **Engine:** GeckoView seit Version 7.0 (Quelle: https://en.wikipedia.org/wiki/Firefox_Focus, **Suchtreffer**). Bis dahin Android-WebView. Mozilla-Blog 2018 bestätigt den Wechsel: „Up until this point, Focus has been powered exclusively by Android's built-in WebView.“ (https://hacks.mozilla.org/2018/09/focus-with-geckoview/, abgerufen).

### Samsung Internet (Android)

- Werbeblocker **nicht eingebaut**: Samsung nennt Drittanbieter-Erweiterungen (Adblock-Erweiterung „AdBlock for Samsung Browser“). Quelle: https://www.samsung.com/us/support/answer/ANS10010468/ (**Suchtreffer**).
- Geheimmodus (Privat) mit Sperre per Biometrie laut Suchtreffer (Samsung-Produktseite https://www.samsung.com/us/apps/samsung-internet/, **Suchtreffer**; Review, Sekundär).
- Lesemodus: nur eine Review (Sekundär), keine Herstellerdokumentation gefunden.
- Der Browser ist geschlossen (kein Quellcode). Engine: nicht belegt.

### Vergleichstabelle

| Funktion | Brave | Focus | Samsung Internet | Ordo-Ziel |
|---|---|---|---|---|
| Werbe-/Trackerblocker | eingebaut, an | eingebaut, an | nur Erweiterung | eingebaut, an, abschaltbar |
| Privatmodus | Shields aktiv | Standard | Geheimmodus, Biometrie | Privatmodus mit Sitzungslöschung |
| Lesemodus | Speedreader | nicht belegt | Review (Sekundär) | Readability (Apache-2.0) |
| Erweiterungen | Brave-Erweiterungen (nicht geprüft) | nicht belegt | Drittanbieter | nur Blocker-Listen, keine Fremd-Erweiterungen (Vorschlag) |
| Download in Ordner | nicht belegt | nicht belegt | nicht belegt | Ziel: Ordo-Ordner über SAF |
| Telemetrie | nicht belegt | Datenschutz-Ziel | nicht belegt | keine, Prüfung im Netzwerkprotokoll |

## 2. b) Killer-Features (Vorschlag)

1. **Blocken als Standard, ohne Schalter-Suche**, mit Anzeige „blockiert: N Anfragen“ pro Seite.
2. **Download direkt in Ordo-Ordner** statt im System-„Downloads“-Ordner. Ordo kann die Datei gleich im Dateimanager zeigen und in den passenden Betrachter (Musik, Video, PDF) öffnen.
3. **Lesemodus plus KI-Zusammenfassung auf dem Gerät.** Der Text bleibt im Gerät (Qwen3.5-4B, siehe 4).
4. **Ehrliche Datenschutz-Zusage**: keine Telemetrie, Prüfung über Netzwerkprotokoll-Test. Dass es sich messen lässt, ist der Unterschied zu Samsung und Brave, deren Telemetrie hier nicht belegt ist.

## 3. c) Open-Source-Bausteine

### Browser-Engine: Android WebView gegen GeckoView

| Merkmal | Android System WebView | GeckoView |
|---|---|---|
| Basis | Chromium, Paket getrennt vom OS seit Android 5.0 (Quelle: https://developer.android.com/develop/ui/views/layout/webapps/webview, abgerufen; Hinweis zu Chromium-Basis) | Mozilla-Engine, als Android-Bibliothek |
| Lizenz | Chromium-Komponente BSD-artig (nicht an Quelle geprüft) | **MPL-2.0** (Maven-POM: https://maven.mozilla.org/maven2/org/mozilla/geckoview/geckoview-omni/162.0.20261204170453/geckoview-omni-162.0.20261204170453.pom, abgerufen). MPL-2.0 ist mit GPL-3.0 kombinierbar, die Datei bleibt MPL. |
| Größe | Teil des System-WebView-Pakets, nicht in der App | **geckoview-arm64-v8a AAR 94 MB**, **geckoview-omni AAR 251 MB** (HTTP-Content-Length, Stand 2026-12-11; AAR ist ein ZIP, also nicht gleich APK-Zuwachs, sondern Richtwert). Zum Vergleich: 2018 nannte Mozilla das GeckoView-AAR „about 37 MB“ (https://hacks.mozilla.org/2018/09/focus-with-geckoview/). |
| Größe der Focus-App | – | 4 MB (WebView) → 38 MB (GeckoView), laut Mozilla-Hilfe (**Suchtreffer**, https://support.mozilla.org/en-US/kb/geckoview-firefox-focus; Seite nicht abrufbar) |
| Updates | über Google Play („Android System WebView“), Versionen z. B. 153 im Aug. 2026 (Suchtreffer: https://support.google.com/product-documentation/answer/14343500?hl=en) | Maven-Releases: `geckoview-omni` **162.0.20261204170453** (04.12.2026), davor 161.0.20261130 und 161.0.20261118 (Maven-Metadaten, https://maven.mozilla.org/maven2/org/mozilla/geckoview/geckoview-omni/maven-metadata.xml). Mehrere Builds je Monat. |
| Erweiterungen | keine Browser-Erweiterungen | WebExtension-Controller vorhanden. uBlock Origin lief im neuen Firefox für Android seit 2020 (https://blog.mozilla.org/addons/2020/02/06/ublock-origin-for-firefox-android-nightly/, **Suchtreffer**). Über 450 Erweiterungen Ende 2023 (Sekundär, ghacks). Eigene GeckoView-App: ein Entwickler berichtet Probleme beim Laden von uBlock Origin (https://discourse.mozilla.org/t/how-to-load-ublock-origin-into-firefox-geckoview/130449, **Suchtreffer**, Einzelbericht). |
| Web-Standards | Chromium-Stand | 2018 schrieb Mozilla, WebView unterstütze nur eine Teilmenge der Web-Standards (Blog-Aussage von 2018, **nicht aktuell geprüft**). |
| Speicher | Mozilla-Blog nennt WebView nicht für Browser gebaut; Google-Doku: „baseline memory usage is higher than standard Android views“ und Instanzen müssen zerstört werden (abgerufen). | nicht gemessen |
| Sicherheitsupdates | über Play (Suchtreffer: Release-Notizen, teils ohne Changelog) | über Maven-Releases |
| Projektstand | Google | **Repo `mozilla-mobile/firefox-android` letzter Push 2024-06-17** (GitHub-API). Die Entwicklung ist laut Repo-Hinweis nach mozilla-central gewandert. Das Maven-Artefakt wird weiter veröffentlicht, aber der öffentliche Repo-Verlauf endet. Risiko, siehe 5. |

**Vorläufiger Befund:** WebView ist klein und sicher aktualisiert, aber für Erweiterungen (Blocker) und Standards eingeschränkt. GeckoView kann Erweiterungen, kostet rund 94 MB pro ABI-AAR und braucht 16-KB-Prüfung (siehe 5). Entscheidung nur nach Messung (Abschnitt 6).

Zusatz: WebView-Warnung der Google-Doku: `addJavascriptInterface` nur mit selbst geschriebenem HTML verwenden; Links fremder Seiten nicht selbst laden (Quelle: developer.android.com WebView-Seite, abgerufen). Gilt für jeden Browser-Entwurf.

### Werbe- und Trackerblocker

| Baustein | Lizenz (Quelle) | Größe / Modell | Pflege | GPL-3.0 |
|---|---|---|---|---|
| **adblock-rust** (Brave-Engine) | MPL-2.0 (README-Badge und GitHub-API: https://github.com/brave/adblock-rust) | Rust-Crate, Listen werden zur Laufzeit geladen; Größe nicht gemessen | Push 2026-12-10, 3 002 Sterne | ja (MPL-2.0 ist mit GPL kombinierbar) |

Hinweis zu adblock-rust: Das README nennt Rust- und NodeJS-Beispiele, **kein Android- oder Kotlin-Binding**. Eine JNI- oder UniFFI-Brücke wäre Eigenbau. Ordo baut llama.cpp schon per NDK (`docs/KI-BEFEHLE.md`), das Muster ist also vorhanden.
| **EasyList** (EasyList, EasyPrivacy) | **doppelt lizenziert: GPLv3 oder CC BY-SA 3.0**, nach Wahl; Namensnennung „The EasyList authors (https://easylist.to/)“ (https://easylist.to/pages/licence.html, abgerufen) | Listen, Größe nicht gemessen | Lizenzseite abgerufen | ja, mit GPLv3-Wahl |
| **uAssets** (uBlock-Listen) | GPL-3.0 (LICENSE-Datei, abgerufen: https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/LICENSE; GitHub-API bestätigt) | Listen | Push 2026-12-10, 6 189 Sterne | ja |
| **uBlock Origin** (Code) | GPL-3.0 (GitHub-API: https://github.com/gorhill/uBlock) | Erweiterung, nur für Firefox-Android/GeckoView nutzbar | Push 2026-12-10, 70 123 Sterne | ja |

Lizenzkonsequenz: EasyList über die GPL-Wahl nutzen (vermeidet CC-BY-SA). Namensnennung in der App-Lizenzseite nötig.

### Lesemodus

| Baustein | Lizenz | Pflege |
|---|---|---|
| **Mozilla Readability** | Apache-2.0 (GitHub-API: https://github.com/mozilla/readability, Lizenzendpunkt bestätigt) | Push 2026-08-04, 11 578 Sterne |

Ein Lauf im WebView (Readability.js per Script) ist der einfachste Weg; eine Kotlin-Portierung wäre Eigenbau.

### Übersetzung

| Baustein | Lizenz (Quelle) | Größe / Modell | Hinweis |
|---|---|---|---|
| **Firefox-Translations-Modelle** | MPL-2.0 (https://api.github.com/repos/mozilla/firefox-translations-models) | Modellgröße nicht gemessen | Push 2025-12-15 (älter als die anderen) |
| **bergamot-translator** (Engine) | MPL-2.0 (https://api.github.com/repos/browsermt/bergamot-translator) | – | Push 2024-05-12 |
| **Helsinki-NLP opus-mt-de-en** (Marian) | Apache-2.0 (https://huggingface.co/Helsinki-NLP/opus-mt-de-en) | Größe nicht gemessen; 349 778 Downloads laut HF | ein Modell je Sprachpaar |
| **NLLB-200-distilled-600M** | **CC-BY-NC-4.0** (https://huggingface.co/facebook/nllb-200-distilled-600M) | 600 M Parameter | **ausschließen**: nicht kommerziell |
| **Qwen3.5-4B** (Übersetzung per Prompt) | Apache-2.0 (https://huggingface.co/Qwen/Qwen3.5-4B) | 2,58 GB, schon in Ordo | Übersetzungsqualität nicht gemessen |

Google ML Kit Translation: nicht geprüft.

### Download-Pfad

- Storage Access Framework: `ACTION_OPEN_DOCUMENT_TREE`, `ACTION_CREATE_DOCUMENT`, `takePersistableUriPermission()` (https://developer.android.com/training/data-storage/shared/documents-files, abgerufen).
- **ACTION_CREATE_DOCUMENT überschreibt nie:** es hängt „(1)“ an (gleiche Quelle).
- **Persistente Rechte gehen verloren**, wenn die Datei verschoben oder gelöscht wird (gleiche Quelle).
- **Ab Android 11 kein Zugriff** über den Baum-Dialog auf den `Download`-Ordner, die Wurzel des internen Speichers und `Android/data` oder `Android/obb` (gleiche Quelle). Ein Standard-Download-Ziel im Systemordner `Download` geht also nicht über den Dialog. Ordo muss einen eigenen Standardordner anbieten.

### Browser-Richtlinie bei Google Play

- Eine eigene Browser-Richtlinie habe ich **nicht** gefunden (mehrere Suchen, Ergebnisse waren Abo-Regeln und allgemeine Seiten).
- Gefunden: Ausnahme in „Device and Network Abuse“: „This restriction does not apply to code that runs in a virtual machine or an interpreter … (such as JavaScript in a webview or browser).“ (https://support.google.com/googleplay/android-developer/answer/9888379?hl=en, abgerufen).
- Nicht geprüft: Richtlinie zum Standardbrowser-Rolle (Android `RoleManager`), Ad-Richtlinien für eingebaute Werbeblockierung (Ordo blockiert, zeigt keine Werbung).
- Empfehlung: vor dem Bau die Play-Console-Hilfe zu „Web browsers“ gegenlesen und Belkis fragen, ob Ordo als Browser im Store erscheinen soll (Änderung der Store-Einordnung).

## 4. d) KI-Einsätze und Modelle

- **Seiten-Zusammenfassung:** Readability-Text → Qwen3.5-4B (Ordo-Modell, Apache-2.0). Kontext 2048 (Ordo-Code `CommandEngine`, `docs/GEDAECHTNIS-PHASE0.md` Zeile 30). Lange Seiten brauchen Teile wie bei der Aufnahme.
- **Gemessen (nur 2B, nicht 4B):** Pixel 11 Pro XL, Qwen3.5-2B Q4_K_M, 4 Threads, CPU: Prompt 99,5 t/s, Ausgabe 20,6 t/s; RAM-Spitze 3,3 GB (`docs/KI-BEFEHLE.md` Zeilen 36–52, Messung 14.11.2026).
- **Rechnung (eigene, kein Messwert):** Ein 2000-Token-Artikel ergibt bei 99,5 t/s rund 20 s reine Verarbeitung des Prompts (2B). 4B ist langsamer, Wert nicht gemessen. Die Ausgabe von 200 Token bei 20 t/s dauert etwa 10 s.
- **Q&A zur Seite:** Die Auswahl der relevanten Passagen bräuchte ein Einbettungsmodell. Ordo hat im Repo keins auf dem Gerät. Modell und Lizenz nicht geprüft.
- **Übersetzung:** Opus-MT (Apache-2.0) ist klein, aber je Sprachpaar ein Modell; Firefox-Translations (MPL-2.0) ist dasselbe Prinzip. Größen und Tempo auf dem Gerät: nicht gemessen.
- **Werbe-/Tracker-Blocker braucht keine KI.** Er ist Liste plus Regel-Engine.

## 5. e) Risiken

- **R1 Engine-Wahl:** WebView ist klein und wird über Play aktualisiert, aber Erweiterungen fehlen. GeckoView hat Erweiterungen, kostet rund 94 MB pro AAR und braucht Pflege. Die Ziel-Entscheidung braucht Messung.
- **R2 GeckoView-Repo:** `mozilla-mobile/firefox-android` hat seit 2024-06-17 keinen Push (GitHub-API). Das Maven-Artefakt wird weiter veröffentlicht (Stand 04.12.2026). Abhängigkeit von einem Artefakt ohne öffentlichen Quellverlauf. Bei Problemen Fork nötig.
- **R3 16-KB-Seiten:** Jede native `.so` im Release-AAB muss 16 KB ausgerichtet sein, Stichtag 1. Februar 2027 (`docs/PLAY-BERECHTIGUNGEN.md` Zeile 376). GeckoView-`.so`-Dateien: **nicht geprüft**.
- **R4 Blocker-Lizenzen:** NLLB (CC-BY-NC) ausschließen. EasyList nur mit GPL-Wahl nutzen. Community-Lizenzen nie einbinden.
- **R5 Sicherheit:** WebView mit `addJavascriptInterface` ist riskant, wenn fremde Seiten darin laden (Google-Warnung, abgerufen). Ordo darf keine Brücke zu Dateisystem-Funktionen öffnen.
- **R6 Download-Ziel:** Systemordner „Download“ ist nicht über den Ordnerdialog erreichbar (Quelle oben). Persistente Rechte verschwinden bei Verschieben.
- **R7 Speicher:** WebView-Instanzen halten Speicher; ohne `destroy()` Gefahr von OOM (Google-Doku, abgerufen).
- **R8 Rechtliches Play:** Keine Browser-Richtlinie gefunden. Ordo als Browser ändert die Store-Einordnung und kann eine Prüfung auslösen.
- **R9 Telemetrie:** Keine Quelle, die Brave oder Samsung als telemetriefrei belegt. Ordo-Anspruch nur über eigene Netzwerk-Tests belegbar.
- **R10 Blocker-Korrektheit:** Falsch-Positive (Seite bricht) sind das häufigste Problem bei Blockern. Ohne Messkorpus nicht bewertbar.

## 6. f) Phasenplan mit prüfbaren Zielen

Vorschläge, an Messwerten zu prüfen.

| Phase | Inhalt | Prüfung (Ziel → Test) |
|---|---|---|
| **0 Engine-Entscheid** | Minimal-App je WebView und GeckoView (arm64); APK-Zuwachs, 16-KB-Check der `.so`, Startzeit, RAM | GeckoView-Zuwachs messen (Ziel ≤ 25 MB im AAB nach Kompression, Vorschlag). 16-KB-ausgerichtet (ELF-Check wie in `MEDIEN-RECHERCHE.md`). |
| **1 Grundbrowser** | Tabs, Adressleiste, Verlauf, Lesezeichen, Privat-Modus, Sitzung löschen, Downloads per SAF in Ordo-Ordner | Ziel: Download landet im gewählten Ordner, Datei öffnet im Ordo-Betrachter. Test: e2e-Lauf auf Pixel und Tab. |
| **2 Blocker** | EasyList + uAssets über Rust-Engine (JNI); Zähler „blockiert“ | Korpus (Abschnitt 7): ≥ 90 % der EasyList-Anfragen blockiert (Vorschlag); Seitenladezeit-Aufschlag ≤ 10 %; Seiten-Bruch ≤ 2 % |
| **3 Lesemodus** | Readability im WebView, Schriftgröße, Dunkelmodus | Korpus: Artikel-Erkennung bei ≥ 90 % der Testseiten (Vorschlag). |
| **4 KI** | Zusammenfassung, Übersetzung (Qwen3.5-4B oder Opus-MT), Q&A optional | 2000-Token-Seite Zusammenfassung in ≤ 60 s auf 8-GB-Gerät (zu messen); Faktentreue von Hand bei 20 Seiten |
| **5 Entscheid GeckoView** | nur wenn WebView Erweiterungen zwingend braucht | Entscheidung nach Phase 2 und 0 |

## 7. g) Tests

### Web-Korpus (vorgeschlagen)

- 100 Seiten: Nachrichten, Shops, Foren, Wikis (deutsch und englisch). Liste noch zu wählen; Lizenz der Liste vor Nutzung prüfen.
- Pro Seite: geladene Anfragen, blockierte Anfragen, Ladezeit, Screenshot, Konsolenfehler. Vergleich WebView gegen GeckoView mit identischer Liste.
- Tracker-Test mit Netzwerkprotokoll: Anfragen an bekannte Tracker-Domains vor und nach Aktivierung.

### Unit-Tests

- Filterparser gegen EasyList-Beispiele (Eigenbau-Teil, Brücke zu adblock-rust).
- Download-Pfad: Dateiname mit „(1)“-Anhang, Rechteverlust nach Verschieben simulieren.

### Geräte

- Pixel 11 Pro XL (Tensor G6) und Tab S9 Ultra; Ergebnisse je Gerät und Datum dokumentieren (Regel in `AGENTS.md`).

## 8. Nicht belegt (offene Punkte)

- Samsung-Internet-Engine und Telemetrie.
- Brave Android: Tor, Erweiterungen, Engine-Details.
- GeckoView-APK-Zuwachs (nur AAR-Größe gemessen, nicht die App).
- Erweiterungen bei WebView (keine Quelle).
- Google-Play-Browserrichtlinie und Standardbrowser-Rolle.
- Größe und Tempo der Übersetzungsmodelle auf dem Gerät.
- Einbettungsmodell für Q&A auf dem Gerät.

## Quellen (Auswahl)

- https://maven.mozilla.org/maven2/org/mozilla/geckoview/geckoview-omni/maven-metadata.xml
- https://maven.mozilla.org/maven2/org/mozilla/geckoview/geckoview-omni/162.0.20261204170453/geckoview-omni-162.0.20261204170453.pom
- https://maven.mozilla.org/maven2/org/mozilla/geckoview/geckoview-arm64-v8a/162.0.20261204170453/geckoview-arm64-v8a-162.0.20261204170453.aar (HEAD-Abfrage)
- https://hacks.mozilla.org/2018/09/focus-with-geckoview/
- https://developer.android.com/develop/ui/views/layout/webapps/webview
- https://developer.android.com/training/data-storage/shared/documents-files
- https://support.google.com/googleplay/android-developer/answer/9888379?hl=en
- https://easylist.to/pages/licence.html
- https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/LICENSE
- https://api.github.com/repos/brave/adblock-rust, /mozilla/readability, /mozilla-mobile/firefox-android, /brave/brave-browser, /brave/brave-core, /gorhill/uBlock (Abfrage 2026-12-11)
- https://api.github.com/repos/mozilla/firefox-translations-models, /browsermt/bergamot-translator
- https://huggingface.co/Helsinki-NLP/opus-mt-de-en, https://huggingface.co/facebook/nllb-200-distilled-600M, https://huggingface.co/Qwen/Qwen3.5-4B
- https://blog.mozilla.org/addons/2020/02/06/ublock-origin-for-firefox-android-nightly/ (Suchtreffer)
- https://support.google.com/product-documentation/answer/14343500?hl=en (Suchtreffer)
- Repo: `app/src/main/AndroidManifest.xml`, `docs/KI-BEFEHLE.md`, `docs/PLAY-BERECHTIGUNGEN.md`, `docs/VISION.md`, `docs/ROADMAP.md`
