# Ordo 3.0 „Schutz“ – Recherche

Stand: 11.12.2026. Ziel: Schutzmodul für Menschen mit wenig Technikerfahrung (Eltern, Großeltern).
Quellenregel: Jede Aussage hat eine URL. Wo nur ein Suchschnipsel oder eine Sekundärquelle vorlag, steht das dabei. Was nicht geprüft werden konnte, steht unter „Lücken“.

---

## 0. Kurzfazit

- **Hypatia ist als Engine tot.** Das Repo ist seit dem 23.12.2024 archiviert und nur lesbar. Der Scanner ist jedoch vom Konzept her passend (Echtzeit, offline, ClamAV-artige Signaturen). Ein Fork oder eigene Pflege wäre nötig. [1]
- **Lizenzrisiko bei ClamAV-Daten.** ClamAV ist GPL-2.0 [2][3]. Hypatia ist AGPL-3.0 [1] und seine Datenbank ist eine abgeleitete Form der ClamAV-Signaturen (Guava-BloomFilter, GPLv2-Credit) [1]. Ob eine abgeleitete Datenbank in Ordo (GPL-3.0) frei weitergegeben werden darf, ist nicht geklärt. Ein ClamAV-Engine-Code in Ordo ist wegen GPLv2 vs. GPLv3 nicht ohne Weiteres zulässig [4].
- **Play Protect erkennt Stalkerware schlecht** (53 % in der EFF/AV-Comparatives-Prüfung 2025), Malwarebytes erkannte 100 %. [5]
- **Stalkerware lässt sich aus einer unrooteten App nur teilweise erkennen.** Indikatorenlisten sind unvollständig [6], und Eltern-Apps aus dem Sideload-Kanal enthielten in einer Studie häufig Stalkerware-Indikatoren [27].
- **Play-Richtlinien sind der harte Engpass.** AccessibilityService ist für Schutz-Apps praktisch nur für Behinderungs-Tools vorgesehen; Antivirus- und Überwachungs-Apps gelten ausdrücklich nicht als Accessibility-Tool. Eine Fernhilfe per Accessibility ist „autonome Aktion“ und verboten. [8]
- **Empfehlung:** 3.0 als Phase 1 nur mit Dateiscan (eigene Signaturen plus YARA), Link- und Betrugsprüfung über Blocklisten mit klarer Lizenz, Berechtigungs-Erklärungen und einer Hilfe-Ansicht ohne Accessibility. Fernhilfe und Stalkerware-Erkennung erst nach Klärung der Play-Policy und der Lizenzen.

---

## 1. Ausgangslage im Ordo-Repo (lokal geprüft)

- Ordo ist GPL-3.0 und kostenlos; Ziel ist der Play Store. [9]
- Das Manifest enthält bereits `MANAGE_EXTERNAL_STORAGE`, `QUERY_ALL_PACKAGES`, `REQUEST_INSTALL_PACKAGES`, `FOREGROUND_SERVICE_SPECIAL_USE` und `FOREGROUND_SERVICE_DATA_SYNC`. Für `QUERY_ALL_PACKAGES` und `MANAGE_EXTERNAL_STORAGE` ist ein Play-Formular nötig. [9][10][11]
- Ein AccessibilityService ist im Manifest nicht vorhanden (laut Inventar). Einführen hieße: neue Play-Deklaration und neue Prüfung. [9][8]
- Lokale Quelle: `docs/PLAY-BERECHTIGUNGEN.md` und `docs/ROADMAP.md`.

---

## 2. On-Device-Malware- und APK-Scan

### 2.1 Was die großen Produkte tun

| Produkt | Befund | Quelle |
|---|---|---|
| Google Play Protect | 53 % Erkennung der getesteten Stalkerware (2025); Stalkerware weist Nutzer teils an, Play Protect zu deaktivieren | [5] |
| Malwarebytes | 100 % der getesteten Stalkerware-Produkte erkannt | [5] |
| ESET, Bitdefender, McAfee, Kaspersky | je alle bis auf ein Produkt erkannt | [5] |
| Trend Micro | 59 % | [5] |

- Die EFF-Prüfung umfasste 17 Stalkerware-Produkte. Die Sample-Zahl je Produkt, das Verfahren und die Falsch-Positiv-Rate stehen nicht im Artikel; sie sind im PDF `avc_stalkerware_2025.pdf` verlinkt, das nicht abgerufen wurde. [5]
- Play Protect ist das Standard-Antivirus vieler Android-Geräte. [5]

Quellen: [5] https://www.eff.org/deeplinks/2025/11/eff-teams-av-comparatives-test-android-stalkerware-detection-major-antivirus-apps

### 2.2 Open-Source-Optionen

| Option | Lizenz | Befund | Größe / Aufwand | Quelle |
|---|---|---|---|---|
| **Hypatia** | AGPL-3.0 („AGPL-3.0 license“ laut Repo; „or later“ laut IzzyOnDroid-Index) | Echtzeit-Scanner für Schreiben/Umbenennen im internen Speicher, offline, Datenbank-Download über HTTPS, Signatur-Prüfung (GPG). **Repo archiviert seit 23.12.2024.** F-Droid-Version 3.14 vom 09.12.2024. | Datenbank als `hypatia-*-bloom.bin` (Größe nicht geprüft) | [1][12][13] |
| **ClamAV** (Signaturen) | GPL-2.0 laut Repo und Website; die Website nennt keine Versionsnummer. Datenbank-Lizenz nicht genannt. | Standard-Engine; Signaturen täglich mehrfach aktualisiert | Engine groß (C); für Android nicht direkt nutzbar ohne Build-Aufwand | [2][3] |
| **YARA** | BSD-3-Clause | Regelbasierte Mustererkennung; Regeln sind leicht selbst zu schreiben und zu prüfen | Klein; Android-Port nicht geprüft | [14] |
| **Androguard** | Apache-2.0 („Other/Proprietary License (Apache Licence, Version 2.0)“ laut PyPI) | Python-Werkzeug zum Zerlegen von APKs; **läuft nicht auf dem Gerät**, eignet sich für Test-Pipelines und Korpus-Analyse | Desktop-Werkzeug | [15][16] |
| **APKiD** | nicht geprüft (PyPI-Seite lieferte keine Metadaten) | Erkennt Packer und Obfuskation; Desktop | – | [17] |
| **Drebin-Ansatz** | Paper; Code-Lizenz nicht geprüft | On-Device-Erkennung mit erklärbaren Merkmalen (Berechtigungen, API-Aufrufe, Komponenten); NDSS 2014 | Modellgröße nicht geprüft | [18] |

Zu Hypatia:
- Die Datenbank ist keine native ClamAV-Datei, sondern serialisierte Guava-BloomFilter-Objekte. Die Credits nennen „ClamAV for the databases (GPLv2)“. [1]
- Daraus folgt: Eine Weiterverwendung oder Neuerstellung der Datenbank in Ordo braucht eine Lizenzprüfung. Dies ist eine Lizenzfrage, keine geprüfte Rechtsauskunft.

### 2.3 Falsch-Positiv-Raten

- **Nicht gefunden.** Die Recherche fand keine belastbare Falsch-Positiv-Quote für On-Device-Scanner auf Consumer-Apps. Die EFF-Prüfung nennt keine Falsch-Positiv-Befunde, untersuchte aber nur Stalkerware. [5]
- Konsequenz: Eigene Messung nötig (Abschnitt 9).

### 2.4 ML-Modelle auf dem Gerät

- Ein erklärbarer, leichter Ansatz ist Drebin (NDSS 2014). Der Datensatz war nur auf Anfrage bei den Autoren erhältlich. [18][19]
- Ein modernes ML-Modell für Malware auf dem Gerät wurde nicht gefunden und nicht geprüft.

---

## 3. Stalkerware- und Spyware-Erkennung

### 3.1 Quellen und Indikatoren

- **Coalition Against Stalkerware**: 2019 von EFF, Kaspersky, Operation Safe Escape und anderen gegründet; Mitglieder mit Malwarebytes, Avira, G Data, Norton. [20]
- **Echap / AssoEchap `stalkerware-indicators`**: Inhalt unter **CC-BY 4.0**. Liefert Paketnamen, Zertifikate, Domains/IPs, `ioc.yaml` (Stalkerware) und `watchware.yaml`, Export als Hosts-Datei, TinyCheck-JSON, MISP, STIX2, Suricata. Die Macher sagen selbst: „not providing a complete detection“, „no guarantee that it is accurate“. [6]
- **MVT** (Amnesty): **Eigene Lizenz** mit Einwilligungsklausel. Laut Projektseite ist MVT ein Forensik-Werkzeug für Fachleute; „Public indicators of compromise are insufficient to determine that a device is clean“. Das Lizenzbeispiel in Sekundärquellen spricht von einer modifizierten MPL-2.0 mit „Consensual Use Restriction“. [7][21]
  - Konsequenz: MVT nicht in Ordo einbinden. Die Lizenz ist mit GPL-3.0 nicht sauber vereinbar. Die Lizenz-Aussage stammt aus einer Sekundärquelle und ist noch zu prüfen.
- **TinyCheck**: nicht abgerufen.

### 3.2 Was eine unrootete Android-App sehen kann (Android 14–17)

Die Stalkerware-Studie 2025 (arXiv 2508.02454) untersuchte 8.421 APKs. Ihre Aussagen:
- Die meisten Fähigkeiten wurden durch Plattform-Änderungen nicht entfernt („none of the capabilities appear to have been removed in recent versions“). [22]
- Device-Admin wurde bei 31,75 % der Samples genutzt und war laut Studie noch bis Android 14 aktivierbar. [22]
- Accessibility/Keylogging bei 7,12 %; Benachrichtigungs-Tracking bei 144 Samples. [22]
- Zielversion der meisten Samples: API 28 (78,61 %). **Android 14–17 wurde also kaum abgedeckt.** [22]

Daraus folgt für Ordo:
- **Gut sichtbar aus eigener App-Sicht:** installierte Pakete (mit `QUERY_ALL_PACKAGES`, Play-Formular nötig [10]), Paket-Zertifikate und -Namen gegen Echap-Indikatoren, Liste aktiver Device-Admins und Accessibility-Dienste (Systemabfrage; Quelle für Android-14–17-Verhalten nicht geprüft).
- **Nicht sicher sichtbar:** Inhalte, Standort-Verläufe und Nachrichten anderer Apps.
- **Nicht geprüft:** Usage-Access, Notification-Listener und ihre Erkennbarkeit in Android 14–17 (die Studie nennt diese Punkte nicht als Fähigkeiten). [22]

Plattform-Hürden:
- **AccessibilityService** muss für Play deklariert werden (Pflicht seit 03.11.2021 ab Zielversion 31). Antivirus, Monitoring, Assistenten und Automatisierung gelten ausdrücklich nicht als Accessibility-Tool. [8]
- **Sideload-Schutz (Android 13+):** Sideloaded Apps dürfen Accessibility und Benachrichtigungszugriff erst nach einer manuellen Freigabe nutzen. Quelle nur Sekundär (Esper-Blog und Nachrichtenseiten), nicht auf developer.android.com. [23][24]
- **Developer-Verifizierung:** Google führt sie stufenweise ein: September 2026 in Brazil, Indonesia, Singapore, Thailand; global 2027. Unregistrierte Apps bleiben über einen erweiterten Ablauf oder ADB installierbar. Das betrifft Verteilung außerhalb von Play. [25]

### 3.3 Warum Stalkerware-Erkennung in einer Schutz-App politisch heikel ist

- Google verbietet Spyware, und ein Verhalten, das „als Spionage am Nutzer“ gilt, kann als Spyware markiert werden. Datenzugriff muss erwartet und vom Nutzer gewollt sein. [26]
- Die Parental-Control-Studie (arXiv 2504.16087) fand bei 8 von 20 sideloaded Eltern-Apps Stalkerware-Indikatoren; die Hälfte hatte keine Datenschutzerklärung. Die eigenen Eltern-Apps sind also selbst Teil des Problems. [27]
- Ordo darf deshalb keine verdeckte Überwachung anderer anbieten. Schutz für Großeltern ist richtig nur als Selbstprüfung und einvernehmliche Hilfe, mit sichtbarer Anzeige.

---

## 4. Betrug, Phishing, Links, Downloads, QR-Codes

### 4.1 Blocklisten und Lizenzen

| Quelle | Lizenz / Bedingungen | Befund | Quelle |
|---|---|---|---|
| **URLhaus** (abuse.ch) | „free of charge under the fair use principles“; Kommerz evtl. kostenpflichtig; Dumps nicht öfter als alle 5 Minuten abrufen; Auth-Key nötig. **CC0 nicht bestätigt.** | Malware-URLs, ClamAV- und IDS-Signaturen | [28] |
| **PhishTank** (Cisco Talos) | Verweis auf Cisco-Nutzungsbedingungen; API-Key nötig; ohne Key nur wenige Downloads pro Tag; Kommerz nicht geregelt | Phishing-URLs | [29] |
| **OpenPhish** | Feed-Bedingungen nicht abgerufen (Seite verweist auf „Terms of Use“, „Academic Use“) | Phishing-URLs | [30] |
| **Google Safe Browsing** | Bedingungen nicht abgerufen (404) | Standard in Chrome | [31] |

### 4.2 On-Device-Klassifikatoren

- **COPS** (arXiv 2402.04173): Smartphone-Pipeline für Smishing und URL-Phishing, Modell 3,46 MB. [32]
- **PhishLang** (arXiv 2408.05667): MobileBERT, aber als Browser-Erweiterung, analysiert Seitenquelltext. Für Ordo nur als Idee. [33]
- **PhishScout** (Hugging Face): 669 KB ONNX, Community-Modell, nicht peer-reviewed. Lizenz nicht geprüft. [34]

### 4.3 Play-Policy für SMS und Anrufprotokoll

- SMS- und Anrufprotokoll-Berechtigungen sind nur für Kernfunktionen erlaubt. Verboten sind unter anderem Familien- und Gerätelokalisierung, Anrufaufzeichnung und Fernsteuerung des Telefons. [35]
- **Folge:** Ein SMS-Scan für Betrugserkennung ist riskant. Sicherer: Nutzer teilt eine Nachricht manuell (Share-Intent) und Ordo analysiert nur diese. Das wird nicht durch Berechtigung, sondern durch Nutzeraktion gedeckt.

---

## 5. Berechtigungs-Audit und einfache Erklärungen

- Ordo hat bereits ein Berechtigungs-Inventar (siehe Abschnitt 1). [9]
- Play verlangt für Nicht-Accessibility-Apps eine In-App-Offenlegung mit aktiver Zustimmung. Sie darf nicht nur in Datenschutz oder AGB stehen. [8]
- Berechtigungen mit hohem Risiko (`QUERY_ALL_PACKAGES`, `MANAGE_EXTERNAL_STORAGE`) brauchen Formulare. Das Formular für `MANAGE_EXTERNAL_STORAGE` erlaubt Antivirus-Apps, deren Kernzweck der Gerätescan ist. [10][11]
- **Konsequenz:** Ordo kann Berechtigungen als Liste mit Klartext anzeigen, ohne sie selbst zu benutzen. Das ist ohne Play-Risiko.

---

## 6. Senioren-Modus und Fernhilfe

- **Accessibility** ist die naheliegende Technik für Fernhilfe. Sie ist für Schutz-Apps nicht vorgesehen; autonome Aktionen sind verboten, deterministische regelbasierte Automatisierung ist erlaubt. Eine Fernhilfe, die Klicks ausführt, fällt wahrscheinlich nicht darunter. [8]
- **Fernsteuerung** des Telefons ist laut SMS-Policy als unzulässiger Zweck genannt (im Kontext SMS und Anrufprotokoll). Ob das für jede Fernhilfe gilt, ist nicht geprüft. [35]
- **Device-Admin** und **Vordergrunddienste**: Typ `specialUse` braucht eine Play-Erklärung; Typ `dataSync` ist für Datenübertragung gedacht, nicht für Dauerbetrieb einer Überwachung. [36][37]
- **Empfehlung:** Fernhilfe als reine Bildschirm-Sitzung über eine vom Nutzer gestartete Verbindung (zum Beispiel per Standard-Dienst des Herstellers oder Teilen-Link). Ohne Accessibility, ohne Hintergrund-Überwachung, mit sichtbarer Statusleiste. Diese Variante ist **nicht geprüft**.
- Die Play-Policy für Fernzugriff-Apps war nicht abrufbar; siehe Lücken.

---

## 7. On-Device-KI (Ordo hat ein llm-Modul)

- **Sinnvoll:** Klartext-Erklärung „Warum warnt die App?“, Analyse einer eingefügten Nachricht, Vorschläge für nächste Schritte.
- **Nicht sinnvoll:** Die KI entscheidet allein über Löschen oder Sperren. Die Erkennung muss regelbasiert und nachprüfbar bleiben.
- **Modelle:** Kleine Klassifikatoren (COPS, PhishScout) sind einfacher zu prüfen als ein LLM. Lizenz und Größe von llama.cpp im Ordo-Build wurden **nicht** geprüft. [Lücke]

---

## 8. Risiken

| Risiko | Folge | Gegenmaßnahme |
|---|---|---|
| Falsch-Positive | Eltern löschen Fotos oder Apps, die sie brauchen | Nie automatisch löschen; Hinweis, nicht Urteil; Quarantäne nur mit Bestätigung |
| Falsch-Negative | „Alles sicher“-Gefühl | Klar kommunizieren: Schutz ist nie vollständig; Indikatoren sind unvollständig [6] |
| Play-Ablehnung | Verlust des Store-Kanals | Accessibility und Überwachungs-Funktionen weglassen; Formulare früh klären [8][10] |
| Lizenz | Vertrieb von GPL-verletzendem Code | ClamAV-Engine nicht bündeln; Hypatia-Daten prüfen; MVT nicht einbinden [1][4][7] |
| Haftung | Schaden durch übersehene Betrugsnachricht | Klare Grenzen im UI; Hinweis auf Polizei und Bank; nicht geprüft: deutsche Rechtslage |
| Missbrauch als Stalkerware | Reputationsschaden, Strafbarkeit möglich | Keine verdeckten Funktionen; sichtbare Anzeige; Datenschutz-Hinweis [26] |
| Eingefrorene Datenquellen | Veraltete Signaturen | Update-Mechanismus mit Datum-Anzeige; Quelle prüfen |

---

## 9. Phasenplan mit prüfbaren Zielen

**Phase 1 – Selbstprüfung und Erklärung (ohne Play-Risiko)**
- Ziel 1.1: Berechtigungs-Liste aller installierten Apps mit Klartext-Erklärung. Prüfung: Unit-Test für Mapping Berechtigung → Text; manuelle Prüfung auf Phone-Breite (412 px).
- Ziel 1.2: Hinweis auf Device-Admins und Accessibility-Dienste (Liste lesen, nicht ändern). Prüfung: Test mit Emulator, zwei Dummy-Dienste.
- Ziel 1.3: Gerät-Status-Ampel mit ehrlichem Text („Ich habe X geprüft, Y nicht“). Prüfung: Textprüfung gegen Liste der nicht geprüften Punkte.

**Phase 2 – Datei- und APK-Scan**
- Ziel 2.1: Eigene YARA-Regeln für APKs und Dateien im Download-Ordner. Prüfung: Test-Korpus (Abschnitt 10), Metriken unten.
- Ziel 2.2: Paketnamen-/Zertifikats-Abgleich gegen Echap-Indikatoren (CC-BY, Namensnennung). Prüfung: Test mit 5 bekannten Stalkerware-Paketnamen aus der Liste (nur Erkennung, keine Löschung). [6]
- Ziel 2.3: Hypatia-Pfad nur, wenn Lizenz der abgeleiteten Datenbank geklärt ist. Prüfung: schriftliche Klärung im Repo-Ordner `docs/`.

**Phase 3 – Link-, Betrugs- und QR-Prüfung**
- Ziel 3.1: Blockliste (URLhaus oder PhishTank je Lizenz) im Hintergrund abgleichen; Abfrage-Limits einhalten (Dumps nicht öfter als alle 5 Minuten). [28][29]
- Ziel 3.2: Nachricht per Teilen-Aktion analysieren (kein SMS-Lesen). Prüfung: Test mit 30 Betrugsbeispielen, Metriken unten.
- Ziel 3.3: QR-Code: Link vor dem Öffnen anzeigen, Domain hervorheben. Prüfung: Test mit 20 harmlosen und 20 Phishing-URLs.

**Phase 4 – Senioren-Modus und Hilfe**
- Ziel 4.1: Große Schrift, eine Aktion pro Bildschirm, kein Hintergrunddienst. Prüfung: Screenshot-Review (Hinweis: lokale KI taugt nicht als harter Prüfer; siehe Projektregeln).
- Ziel 4.2: Fernhilfe nur nach Klärung der Play-Policy. Prüfung: schriftliche Freigabe vor Umsetzung.

---

## 10. Tests und Metriken

**Korpora (Zugangsbedingungen beachten):**
- **AndroZoo**: Malware- und Benign-APKs; Zugang über Antrag, Kontakt androzoo@uni.lu; Access-Conditions-Seite nicht abgerufen. [38]
- **Drebin-Datensatz**: nicht öffentlich, Anfrage bei Autoren. [18][19]
- **Stalkerware-Samples**: Hashes und Paketnamen in `samples.csv` (CC-BY); APKs nicht verteilen. [6]
- **Benign-Korpus**: eigene APKs aus F-Droid-Quellen. Lizenz der APKs je Projekt prüfen; Google-Play-APKs nicht ohne Erlaubnis nutzen. Nicht geprüft: F-Droid-Nutzungsbedingungen.

**Metriken:**
- Erkennungsrate (Recall) auf Malware-Korpus, getrennt nach Stalkerware und sonstigem Malware.
- Falsch-Positiv-Rate auf Benign-Korpus (Ziel: unter 1 %; Begründung: „nicht geprüft“, Zielwert ist Annahme).
- Phishing: Precision und Recall auf Betrugs-URLs und harmlosen URLs, je 500.
- Laufzeit und Speicher auf einem Mittelklasse-Gerät (Testgerät laut Projektnotiz: Dev-Handy A15).

**Negative Tests:** Löschen nie automatisch; kein Zugriff auf Nachrichteninhalte; Ausgabe bei fehlendem Netz.

---

## 11. Lizenz-Matrix (Stand der Recherche)

| Komponente | Lizenz | Mit GPL-3.0 (Ordo) | Status |
|---|---|---|---|
| Hypatia Code | AGPL-3.0 [1] | Kombination nach FSF erlaubt: GPLv3 und AGPLv3 dürfen verlinkt werden [4] | Repo archiviert |
| ClamAV Engine | GPL-2.0 [2][3] | GPLv2-only ist nicht mit GPLv3 kombinierbar [4]; „or later“ nicht geklärt | Nicht bündeln |
| ClamAV-Signaturen | GPL-2.0 (Credit) [1] | Nicht geklärt | Prüfen |
| YARA | BSD-3-Clause [14] | Kompatibel (nicht von FSF-Liste bestätigt) | Nutzbar |
| Androguard | Apache-2.0 [15] | Nicht geprüft (FSF-Liste nicht abgerufen) | Desktop-Werkzeug |
| APKiD | nicht geprüft | – | offen |
| Echap stalkerware-indicators | CC-BY 4.0 [6] | Daten, Namensnennung nötig | nutzbar mit Nennung |
| MVT | eigene Lizenz mit Einwilligungsklausel [7] | Nicht kompatibel | nicht einbinden |
| URLhaus | Fair-Use, kein CC0 bestätigt [28] | Nicht geklärt | prüfen |
| PhishTank | Cisco-Bedingungen [29] | Kommerz nicht geregelt | prüfen |
| OpenPhish | nicht abgerufen [30] | – | prüfen |
| Safe Browsing | nicht abgerufen [31] | – | prüfen |

Hinweis: Dies ist eine Quellenprüfung, keine Rechtsberatung.

---

## 12. Lücken (nicht geprüft oder nur über Sekundärquellen)

- Keine Falsch-Positiv-Zahlen für On-Device-Scanner außer der EFF-Erkennungsrate. [5]
- Keine Android-14–17-Quellen für Usage-Access, Notification-Listener, Device-Admin-Verhalten auf developer.android.com (die fetch-Versuche schlugen fehl, der Android-Versionsindex war nicht abrufbar). [22]
- Die Play-Policy „Device and Network Abuse“ (Seite 9888379) war nur als Suchschnipsel verfügbar. [39]
- Die Play-Spyware-Seite nennt Familien-Monitoring nicht direkt; die Familien-Policy wurde nicht abgerufen. [26]
- Die Sideload-Accessibility-Sperre (Android 13+) stammt aus Sekundärquellen, nicht aus developer.android.com. [23][24]
- Play-Policy für Fernzugriff-Apps: nicht gefunden.
- Malwarebytes, Bitdefender, Kaspersky: Produktseiten nicht abgerufen, nur die EFF-Prüfung. [5]
- llama.cpp-Lizenz und Modellgrößen für den Ordo-Build: nicht geprüft.
- Hypatia-Datenbankgröße: nicht geprüft.
- TinyCheck: nicht abgerufen.
- Deutsche Rechtslage (Haftung, Strafbarkeit von Überwachungs-Apps): nicht geprüft.

---

## Quellen

[1] https://github.com/Divested-Mobile/Hypatia (Lizenz „AGPL-3.0 license“, ClamAV-Datenbank, Archivierung 23.12.2024); F-Droid-Index: https://f-droid.org/en/packages/us.spotco.malwarescanner/ ; IzzyOnDroid: https://apt.izzysoft.de/ftp/repo/fdroid/index/apk/us.spotco.malwarescanner?repo=main
[2] https://github.com/Cisco-Talos/clamav (Lizenz GPL-2.0; README: „licensed for public/open source use under the GNU General Public License, Version 2 (GPLv2)“)
[3] https://www.clamav.net/about („ClamAV® is an open-source (GPL) anti-virus engine“)
[4] https://www.gnu.org/licenses/gpl-faq.html (Antwort „Is GPLv3 compatible with GPLv2?“; „In what ways can I link or combine AGPLv3-covered and GPLv3-covered code?“)
[5] https://www.eff.org/deeplinks/2025/11/eff-teams-av-comparatives-test-android-stalkerware-detection-major-antivirus-apps
[6] https://raw.githubusercontent.com/AssoEchap/stalkerware-indicators/master/README.md (CC-BY; Hinweise zur Unvollständigkeit) ; Projekt: https://github.com/AssoEchap/stalkerware-indicators
[7] https://github.com/mvt-project/mvt (Lizenz-Verweis, Einwilligungsaussage, Hinweis auf IOCs); Lizenzdetail (Sekundär): https://pypi.org/project/mvt/ und https://docs.mvt.re/en/latest/license/
[8] https://support.google.com/googleplay/android-developer/answer/10964491 (Accessibility API-Policy)
[9] Lokal: docs/PLAY-BERECHTIGUNGEN.md und docs/ROADMAP.md
[10] https://support.google.com/googleplay/android-developer/answer/16558241?hl=en (Permissions and APIs that Access Sensitive Information; QUERY_ALL_PACKAGES-Formular; VpnService-Ausnahme für Security-Apps)
[11] https://support.google.com/googleplay/android-developer/answer/10467955 (All files access; Antivirus-Apps als erlaubte Kategorie)
[12] https://f-droid.org/de/packages/us.spotco.malwarescanner/ (Echtzeit-Scanner, offline; Stand Version 3.14)
[13] https://sourceforge.net/projects/hypatia.mirror/ (Lizenz-Angabe Sekundär)
[14] https://raw.githubusercontent.com/VirusTotal/yara/master/COPYING (BSD-3-Clause)
[15] https://pypi.org/project/androguard/ (Lizenz Apache-2.0; Zweck „full python tool to play with Android files“)
[16] https://github.com/androguard/androguard (Repo; nicht direkt abgerufen)
[17] https://pypi.org/project/apkid/ (Seite lieferte keine Metadaten)
[18] https://www.ndss-symposium.org/ndss2014/drebin-effective-and-explainable-detection-android-malware-your-pocket (Drebin; Paper-PDF: https://mlsec.tu-berlin.de/docs/2014-ndss.pdf) – Angaben zu Datensatz aus Suchergebnissen
[19] Datensatz-Zugang laut Sekundärquelle, Suchergebnis: https://arxiv.org/pdf/1803.03544 (nicht im Detail geprüft)
[20] https://www.eff.org/press/releases/eff-antivirus-companies-and-human-rights-groups-launch-coalition-combat-stalkerware (Coalition, Gründung 2019; Mitglieder, Suchergebnis)
[21] https://docs.mvt.re/en/latest/license/ (Lizenz-Sekundärquelle, Suchergebnis)
[22] https://arxiv.org/html/2508.02454v1 („Thwart Me If You Can“, Jadhav, Bao, Bindschaedler; 8.421 Samples; Zielversionen API 28)
[23] https://www.esper.io/blog/android-13-sideloading-restriction-harder-malware-abuse-accessibility-apis (Sekundär)
[24] https://www.kaspersky.com/blog/android-restricted-settings/49991/ (Sekundär; Einschätzung der Schutzwirkung)
[25] https://support.google.com/android-developer-console/answer/16561738 (Developer-Verifizierung; Zeitplan laut Suchergebnis); Entwicklerleitfaden: https://developer.android.com/developer-verification/guides
[26] https://support.google.com/googleplay/android-developer/answer/14745000 (Spyware-Policy, Auszüge)
[27] https://arxiv.org/abs/2504.16087 („Surveillance Disguised as Protection“, Maier, Tanczer, Klausner, 2025)
[28] https://urlhaus.abuse.ch/api/ (Fair-Use, 5-Minuten-Regel, Auth-Key)
[29] https://phishtank.org/developer_info.php (Cisco-Bedingungen, API-Key)
[30] https://openphish.com/ (verweist auf Feeds, Terms; nicht abgerufen)
[31] https://developers.google.com/safe-browsing/v4/terms-of-service (404, nicht abgerufen)
[32] https://arxiv.org/abs/2402.04173 (COPS; Suchergebnis)
[33] https://arxiv.org/abs/2408.05667 (PhishLang; Suchergebnis)
[34] https://huggingface.co/saidutta69/PhishScout-v2 (Suchergebnis, Community-Modell)
[35] https://support.google.com/googleplay/android-developer/answer/9047303 (SMS und Anrufprotokoll; Liste unzulässiger Zwecke: Familien-Lokalisierung, Anrufaufzeichnung, Fernsteuerung)
[36] https://developer.android.com/develop/background-work/services/fgs/service-types (Typen; `specialUse` braucht Play-Erklärung; `dataSync`; `shortService`)
[37] https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start (Hintergrundstart-Einschränkungen; Android 12+)
[38] https://androzoo.uni.lu/ (Kontakt; Access-Conditions-Seite nicht abgerufen)
[39] https://support.google.com/googleplay/android-developer/answer/9888379 (Device and Network Abuse; nur Snippet) ; Ergänzung: https://support.google.com/googleplay/android-developer/answer/16559646?hl=en (Prinzip: kein unbefugter Eingriff in andere Apps oder Geräte)
