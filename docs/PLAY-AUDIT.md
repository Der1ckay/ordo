# Play-Prüfung für Ordo 0.7.0

Stand: 15. November 2026. Geprüft: Branch `feat/restore` (Ordo 0.7.0, `versionCode` 15, Paket `com.beko2210.ordo`).
Grundlage: `app/src/main/AndroidManifest.xml`, `app/build.gradle`, der Quelltext und das zusammengeführte Manifest des
Beta-Builds 0.7.0 auf pop-os (`processBetaManifest`, gebaut am 15.11.2026 um 16:24). Werkzeug: Skill
`play-policy-insights` (Ergebnis: keine kritischen oder wichtigen Verstöße) und Prüfung von Hand.
Die Hintergründe und Quellen zu jeder Berechtigung stehen in [PLAY-BERECHTIGUNGEN.md](PLAY-BERECHTIGUNGEN.md).
Diese Datei ist die Liste zum Abhaken.

Status: **ok** = nichts zu tun. **Play Console** = Belkis trägt etwas ein. **Änderung** = Code oder Text muss sich ändern.

## Übersicht

| # | Anforderung | Status |
| --- | --- | --- |
| 1 | Ziel-API: neue Apps und Updates brauchen ab 31.08.2026 API 36 | **ok**: `targetSdk 36` |
| 2 | `android:exported` bei jeder Komponente mit Intent-Filter | **ok**: alle gesetzt |
| 3 | `MANAGE_EXTERNAL_STORAGE` (Zugriff auf alle Dateien) | **Play Console**: Formular, Text A |
| 4 | `QUERY_ALL_PACKAGES` (installierte Apps sehen) | **Play Console**: Formular, Text B |
| 5 | `REQUEST_INSTALL_PACKAGES` (APK installieren) | **Play Console**: Formular, Text C |
| 6 | Vordergrunddienste: `dataSync` (Dateiaufträge), `specialUse` (FTP-Server) | **Play Console**: Formular + 2 Videos, Texte D und E |
| 7 | `REQUEST_DELETE_PACKAGES`, `INSTALL_SHORTCUT`, `POST_NOTIFICATIONS`, `WAKE_LOCK`, Netz | **ok**: kein Formular |
| 8 | Unverschlüsselter Verkehr (`usesCleartextTraffic`) | **ok**: nötig für FTP und HTTP-WebDAV zu eigenen Servern |
| 9 | Datensicherheit (Data safety) | **Play Console**: „keine Daten erhoben“, Abschnitt F |
| 10 | Datenschutzerklärung stimmt mit dem Code überein | **ok**: Adresssuche nur auf Tipp, im Text genannt, Abschnitt G |
| 11 | Konten und Kontolöschung | **ok**: Ordo hat keine Konten |
| 12 | App-Zugriff für Prüfer (Login-Daten) | **Play Console**: „ohne Einschränkung nutzbar“ |
| 13 | Familien-Richtlinie | **Play Console**: Zielgruppe 18+, dann gilt sie nicht |
| 14 | Werbung | **Play Console**: „Keine Werbung“ |
| 15 | Download von Code (KI-Modell) | **ok**: das Modell sind Daten, kein Code |
| 16 | 16-KB-Speicherseiten (Pflicht ab 01.02.2027) | **ok**: `-Wl,-z,max-page-size=16384` in `llm/src/main/cpp/CMakeLists.txt`, Prüfung mit `utils/check-16k.sh` |
| 17 | Käufe und Bezahlinhalte | **ok**: Ordo ist ganz kostenlos, ohne In-App-Kauf und ohne Werbung |
| 18 | Store-Eintrag nennt den Dateimanager als Kernfunktion | **ok**: Store-Texte Deutsch und Englisch in `fastlane/metadata/android/`, Abschnitt I |

## 1. Ziel-API

`targetSdk 36`, `minSdk 24`, `compileSdk 37` (`app/build.gradle`). Das zusammengeführte Manifest des Beta-Builds zeigt
`targetSdkVersion="36"`. Quelle, gelesen am 15.11.2026: [Target API level](https://developer.android.com/google/play/requirements/target-sdk),
„Starting August 31 2026: New apps and app updates must target Android 16 (API level 36) or higher“.

## 2. Exportierte Komponenten

Alle 10 Komponenten mit Intent-Filter setzen `android:exported` ausdrücklich (9 Activities, Kachel-Dienst). Die übrigen
haben keinen Filter und sind damit nicht exportiert. Von außen erreichbar ohne Filter sind nur Bibliotheksteile mit
Schutzrecht: `rikka.shizuku.ShizukuProvider` (`INTERACT_ACROSS_USERS_FULL`) und
`androidx.profileinstaller.ProfileInstallReceiver` (`DUMP`), beide nur für System und Shell. Keine Änderung nötig.

Berechtigungen, die erst Bibliotheken ins zusammengeführte Manifest bringen: `USE_BIOMETRIC`, `USE_FINGERPRINT`
(Tresor-Sperre), `moe.shizuku.manager.permission.API_V23` (Shizuku), `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (androidx).
Keine davon braucht ein Formular.

## 3. Texte für die Berechtigungsformulare

Ort: Play Console → App-Inhalte → Sensible Berechtigungen und APIs. Voraussetzung für A und B: Die Store-Beschreibung
nennt „Dateimanager“ als Kernfunktion.

**A. Zugriff auf alle Dateien (`MANAGE_EXTERNAL_STORAGE`)**
Kurz: Ordo ist ein Dateimanager und muss Ordner außerhalb des eigenen App-Ordners verwalten. Der Nutzer erteilt das in
den Android-Einstellungen und kann es ablehnen.
Kernzweck im Formular: „Dateiverwaltung“ (File management).

```
Ordo is a file manager. Its core function is to browse, open, copy, move, rename, compress and delete files and folders anywhere on shared storage, including folders outside the app's own directory. The Storage Access Framework and MediaStore cannot do this, because the user manages whole directory trees across all volumes, not single documents or media files. Ordo checks Environment.isExternalStorageManager() and sends the user to the system "All files access" screen. The user can refuse. File contents never leave the device unless the user copies them to a server they set up or shares them with another app.
```

**B. Installierte Apps sehen (`QUERY_ALL_PACKAGES`)**
Kurz: Ordo zeigt alle installierten Apps, sichert ihre APKs, startet die Deinstallation und zeigt, welcher App eine
Datei gehört. Die Liste bleibt auf dem Gerät.

```
Ordo is a file manager. It lists every installed app so the user can see each app's APK files, save those APKs to Download/Ordo APKs, uninstall an app, and see which app owns a file in the file permissions screen. The home screen shows how many apps are installed. A fixed <queries> list cannot show apps the user installs later. The app inventory stays on the device: Ordo has no server, no ads and no analytics, and the list is never sold or shared.
```

**C. Pakete installieren (`REQUEST_INSTALL_PACKAGES`)**
Kurz: Tippt der Nutzer auf eine APK-Datei, übergibt Ordo sie an den Android-Installer. Ordo aktualisiert sich nicht
selbst und lädt keine APKs herunter.

```
Ordo is a file manager. When the user taps an APK file in the file list or inside an archive, Ordo hands it to the system package installer (ACTION_INSTALL_PACKAGE). The user confirms every installation in the system dialog. Ordo never installs packages silently, never updates itself and does not download APKs.
```

## 4. Vordergrunddienste (`dataSync`, `specialUse`)

Ort: Play Console → App-Inhalte → Vordergrunddienste. Je Dienst Beschreibung, Auswirkung und ein Video.
`FileJobService` läuft als `dataSync`: ab Android 15 höchstens 6 Stunden am Tag im Hintergrund, danach bricht der
Auftrag mit Benachrichtigung ab. `FtpServerService` bleibt `specialUse`. Begründung und Risiko stehen in
[PLAY-BERECHTIGUNGEN.md](PLAY-BERECHTIGUNGEN.md), Abschnitt 7.

**D. `FileJobService`, Dateiaufträge**
Kurz: Läuft, solange ein vom Nutzer gestarteter Auftrag (Kopieren, Verschieben, Löschen, Packen, Entpacken) dauert,
mit sichtbarer Benachrichtigung.

Typ `dataSync`, Anwendungsfall „Local processing: Other“. Beschreibung:
```
FileJobService runs a file operation the user started in Ordo: copy, move, delete, archive, backup or restore, also to or from a network folder the user added. A notification shows the progress until the operation finishes or the user cancels it.
```
Auswirkung, wenn Android den Dienst stoppt:
```
The operation stops part way. Files already copied stay, the rest is missing, and the user has to start the operation again.
```
Video: Ordner lange antippen → Kopieren → Ziel wählen → Einfügen → Benachrichtigung mit Fortschritt zeigen.

**E. `FtpServerService`, FTP-Server**
Kurz: Läuft, solange der Nutzer den FTP-Server eingeschaltet hat, mit Adresse und Stopp-Knopf in der Benachrichtigung.

Beschreibung:
```
The user switches on Ordo's FTP server to share files with other devices on the local network. It runs until the user stops it. A notification shows the server address and a stop action the whole time. The user expects the server to keep running longer than the 6-hour background limit of dataSync, so the service uses specialUse.
```
Auswirkung:
```
Other devices on the network lose access to the files until the user switches the FTP server on again.
```
Video: Menü → FTP-Server → Einschalten → Benachrichtigung mit Adresse und „Stopp“ zeigen → Stopp antippen.

## 5. Weitere Berechtigungen ohne Formular

- `REQUEST_DELETE_PACKAGES`: Deinstallieren aus der App-Liste (`apps/AppsFragment.kt`, `ACTION_UNINSTALL_PACKAGE`).
  Android fragt jedes Mal nach.
- `INSTALL_SHORTCUT`: Ordner-Verknüpfung auf dem Startbildschirm. Nötig für Android 7 (`minSdk 24`), ab Android 8
  ersetzt `ShortcutManagerCompat` sie.
- `POST_NOTIFICATIONS`: ab Android 13 zur Laufzeit erfragt, mit Begründungsdialog (`FileListFragment`).
- `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `WAKE_LOCK`: eigene Server, FTP-Server, SMB-Suche, „Auf Fernseher abspielen“, KI-Modell, Stimmmodell. Der Stand der Formularfragen steht in [PLAY-DATENSICHERHEIT.md](PLAY-DATENSICHERHEIT.md).
- `WRITE_EXTERNAL_STORAGE`: nur bis Android 12L (`maxSdkVersion 32`).

## F. Datensicherheit (Data safety)

Ort: Play Console → App-Inhalte → Datensicherheit. Antworten:

| Frage | Antwort |
| --- | --- |
| Erhebt oder teilt die App erforderliche Nutzerdaten? | **Offen.** Nicht hier entscheiden. Was das Gerät verlässt, und welche Formularfragen der Inhaber selbst gegen die FAQ prüft, steht in [PLAY-DATENSICHERHEIT.md](PLAY-DATENSICHERHEIT.md) |
| Link zur Datenschutzerklärung | `https://beko2210.github.io/ordo/datenschutz.html`. Ob die veröffentlichte Seite denselben Stand wie `legal.xml` hat, ist hier nicht erneut geöffnet worden |

Die frühere Antwort „Nein“ und der Satz, der Modell-Download enthalte keine Nutzerdaten, gelten nicht mehr. Der Download öffnet eine Verbindung; die IP-Adresse sieht der antwortende Rechner, und `DialogModel` setzt keinen eigenen `User-Agent`. Ob das Formular das zählt, ist die offene Frage in `PLAY-DATENSICHERHEIT.md`. Maßstab bleibt [10787469](https://support.google.com/googleplay/android-developer/answer/10787469), gelesen am 15.11.2026; der Antworttext der IP-Frage war im abgerufenen Inhalt nicht enthalten.

## G. Datenschutzerklärung: ok

Die Eigenschaften eines Fotos oder Videos mit GPS-Daten zeigen zuerst nur die Koordinaten. Erst der Tipp auf „Adresse
anzeigen“ fragt den Android-Geocoder (`fileproperties/FilePropertiesTabFragment.kt`, `addAddressItem`; genutzt von
`image/FilePropertiesImageTabFragment.kt` und `video/FilePropertiesVideoTabFragment.kt`). Auf den meisten Geräten
schickt Android die Koordinaten dafür an Google. Ordo erhebt sie nicht selbst. Die Datenschutzerklärung
(`app/src/main/res/values*/legal.xml`, Webseiten per `utils/legal-pages.py`) nennt das in der Kurzfassung und unter
„Daten auf deinem Gerät“: Ordo sucht eine Adresse nur auf Tipp und sendet die Koordinaten nicht selbst.

## Konten, App-Zugriff, Zielgruppe, Werbung

- **Konten (11):** Ordo legt keine Konten an. Zugangsdaten für eigene FTP-, SFTP-, SMB- und WebDAV-Server bleiben auf dem
  Gerät. Keine Lösch-URL nötig ([Kontolöschung](https://support.google.com/googleplay/android-developer/answer/13327111)).
- **App-Zugriff (12):** „Alle Funktionen sind ohne besonderen Zugriff verfügbar“ wählen. Keine Prüfer-Zugangsdaten.
- **Zielgruppe (13):** nur „18 und älter“ wählen. Damit gilt die Familien-Richtlinie nicht. Frage „Spricht die App Kinder
  an?“: Nein.
- **Werbung (14):** „Nein, meine App enthält keine Werbung.“
- **Einstufung:** Fragebogen als Kategorie „Dienstprogramm, Produktivität“. Keine Gewalt, kein Glücksspiel, kein
  Austausch zwischen Nutzern.

## 15. KI-Modell und Root

Das Modell (Qwen3.5-4B, 2 583 221 408 Bytes) ist eine Datendatei, festgelegt auf eine Revision und per SHA-256 geprüft
(`ai/CommandModel.kt`). Ordo lädt keinen ausführbaren Code nach. Root und Shizuku sind optional. Sie wirken nur, wenn der Nutzer sie auf dem
Gerät eingerichtet und Ordo dort freigegeben hat (Einstellung „Root“, Standard „automatisch“).

Wann Root greift, entscheidet `LinuxPath.rootCheck` am Ziel eines Pfads, Komponente für Komponente und jeden Symlink
Schritt für Schritt (`readlink`). So öffnet sich `/sdcard` ohne Root. Ein Symlink in einem Ordner, den Ordo ohne Root
erreicht (andere Apps können dort Links anlegen), führt nie zu Root, auch nicht bei „immer“: Ordo greift dann ohne Root
zu, und Kopieren oder Verschieben zwischen so einem Pfad und einem Root-Ort bricht mit „symbolic link in a shared
folder“ ab. Bekannte Grenze: Zwischen dieser Prüfung und dem Zugriff kann eine andere App den Link noch austauschen
(TOCTOU). Das ließe sich nur im Root-Dienst selbst schließen (Öffnen mit `O_NOFOLLOW` je Komponente) und ist nicht
gebaut.

## I. Store-Texte

Titel, Kurz- und Langbeschreibung liegen in `fastlane/metadata/android/en-US` und `de-DE` („Ordo – File Manager with
AI“, „Ordo – Dateimanager mit KI“). Sie nennen „file manager“ / „Dateimanager“ als Kernfunktion, die Grundlage für die
Formulare A und B. Die Texte und Bilder von Material Files sind entfernt. Datensicherheit und Altersfreigabe:
[PLAY-DATENSICHERHEIT.md](PLAY-DATENSICHERHEIT.md).

## Nicht geprüft

- Ob Google `specialUse` für den FTP-Server annimmt. Das entscheidet die Prüfung.
- Das zusammengeführte Manifest des Release-Bundles (geprüft wurde der Beta-Build mit gleichem Quellstand).
- Welche Daten der Android-Geocoder genau an Google sendet.
- Die Adressabfrage auf einem Gerät: nur Build und Unit-Tests, kein Gerätelauf.
- Die Antwort-Schalter der Data-safety-Seite. Die Frage, ob die App Daten erhebt, ist offen, siehe [PLAY-DATENSICHERHEIT.md](PLAY-DATENSICHERHEIT.md).
