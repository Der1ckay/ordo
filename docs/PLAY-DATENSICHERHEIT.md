# Play Console: Datensicherheit und Altersfreigabe

Stand: 6. Dezember 2026, Code von Ordo 1.0.3 (`versionName` in `app/build.gradle`). Antworten zum Abtippen in die Play Console, jede
mit Beleg im Code. Hintergrund zu den Berechtigungen steht in [PLAY-BERECHTIGUNGEN.md](PLAY-BERECHTIGUNGEN.md).

Regeln von Google, gelesen am 15. November 2026 in
[Data safety](https://support.google.com/googleplay/android-developer/answer/10787469):

- **Erheben** heißt: Daten verlassen über die App das Gerät. Was nur auf dem Gerät verarbeitet wird, gibt man nicht an.
- **Teilen** heißt: erhobene Daten gehen an Dritte. Keine Weitergabe ist eine Aktion, die der Nutzer selbst auslöst
  und erwartet.
- Lädt der Nutzer Daten in sein eigenes Konto (Beispiel Drive, Dropbox) und die App liest sie dabei nicht selbst
  aus, ist das keine Erhebung durch die App.
- IP-Adressen gibt man an, je nachdem, wofür die App sie nutzt (Beispiel: Standort bestimmen).
- Auch eine App, die nichts erhebt, füllt das Formular aus und verlinkt eine Datenschutzerklärung.

## 1. Datensicherheit: Antworten

| Frage im Formular | Antwort |
| --- | --- |
| Erhebt oder teilt deine App erforderliche Nutzerdatentypen? | **Offen.** Der Inhaber entscheidet das in der Console. Was das Gerät verlässt, steht in Abschnitt 2. Ob Google die IP-Adresse bei einem vom Nutzer gestarteten Download, die Angaben in der Rückmeldung, die Koordinaten beim Adressdienst oder die Übertragung an den Fernseher im eigenen Netz als Erhebung zählt, entscheidet dieser Text nicht. Maßstab: [Data safety](https://support.google.com/googleplay/android-developer/answer/10787469), gelesen am 15. November 2026. Der Antworttext der IP-Frage war darin nicht enthalten |
| Datenschutzerklärung | `https://beko2210.github.io/ordo/privacy.html` (deutsch: `…/datenschutz.html`) |
| Konten | Ordo legt keine Konten an. Ein Konto beim Entwickler gibt es im Code nicht |

Die Folgefragen (Verschlüsselung auf dem Transportweg, Löschanfragen) hängen an der ersten Antwort. Solange sie offen
ist, bleiben die Folgefragen offen. Wird sie „Ja“, darf „alle Daten auf dem Transportweg verschlüsselt“ nicht
angekreuzt werden: FTP, WebDAV über `http` (`dav` in `provider/webdav/client/Protocol.kt`), SMB und die Datei an den
Fernseher können unverschlüsselt laufen (`android:usesCleartextTraffic="true"`). Beide Modell-Downloads nutzen `https`.

## 2. Was das Gerät verlässt

Ordo hat `INTERNET`, `ACCESS_NETWORK_STATE` und `ACCESS_WIFI_STATE` (`app/src/main/AndroidManifest.xml`). Diese
Wege nutzen das Netz:

| Vorgang | Wer löst aus | Wohin | Im Code | Einordnung |
| --- | --- | --- | --- | --- |
| KI-Modell laden | Nutzer richtet KI-Befehle ein | Hugging Face, feste Adresse | `ai/CommandModel.kt`: feste URL, `DownloadManager`, SHA-256-Prüfung | Offen, siehe unten |
| Bild-KI-Modell laden | Nutzer benutzt einen Teil des Werkzeugs „KI“ im Bildeditor und bestätigt | Hugging Face, `Beko2210/ordo-models` an einem festen Commit | `editor/image/ai/ImageAiModel.kt`: feste URLs, `DownloadManager`, SHA-256-Prüfung. Bilder werden nie hochgeladen | Offen, wie das KI-Modell |
| FTP-, SFTP-, SMB-, WebDAV-Client | Nutzer trägt Server ein | Server des Nutzers | `provider/ftp`, `sftp`, `smb`, `webdav` | Offen. Dateien und die IP gehen an den eingetragenen Server. Ob das Formular das als Erhebung zählt, entscheidet der Inhaber |
| Eingebauter FTP-Server | Nutzer startet ihn | Geräte im eigenen Netz | `ftpserver/FtpServerService.kt` | Offen. Dateien gehen an Geräte, die der Nutzer anspricht |
| Teilen, Öffnen mit | Nutzer | andere App auf dem Gerät | `Intent.ACTION_SEND`, `ACTION_VIEW` | Die andere App ist auf dem Gerät. Ob das Formular das als Weitergabe zählt, ist offen |
| Sicherung | Nutzer wählt Ziel | USB-Stick oder Speicherort im System-Dialog | `backup/BackupFragment.kt` (`ACTION_CREATE_DOCUMENT`) | Die gewählte App überträgt, Ordo liest nichts aus. Ob das Formular das zählt, ist offen |
| Links in „Über“ | Nutzer tippt | Browser | `about/AboutFragment.kt` | Verlässt die App. Ordo selbst verbindet sich nicht |
| Dialog freistellen plus | Nutzer tippt auf „Laden“ und bestätigt | GitHub, feste Adresse | `viewer/video/sound/DialogModel.kt`: `HttpURLConnection`, SHA-256-Prüfung | Offen, siehe unten |
| Auf Fernseher abspielen | Zwei Schritte, siehe unten | Fernseher im eigenen WLAN | `player/cast/CastDiscovery.kt`, `CastClient.kt`, `CastFileServer.kt` | Offen, siehe unten |
| SMB-Suche im WLAN | Nutzer öffnet „Computer im LAN“ | jede Adresse im eigenen Subnetz | `storage/LanSmbServerListLiveData.kt` | Offen. Namensanfragen, keine Dateiinhalte. Nicht an den Entwickler |
| Bewerten, Teilen, Rückmeldung | Nutzer tippt in den Einstellungen | Play-Seite, Teilen-Dialog oder GitHub | `about/RateOrdo.kt`, aufgerufen aus `settings/SettingsPreferenceFragment.kt` | Offen, siehe unten |

**Modell-Download (KI-Befehle).** Der Nutzer richtet die KI-Befehle ein. `CommandModel.startDownload` übergibt
`DownloadManager` die feste Adresse, den Titel „Ordo KI“, ob mobile Daten erlaubt sind, und den Zielordner im
app-eigenen Speicher. Keine Dateinamen des Nutzers, keine Befehle, kein Konto, keine Werbe-ID. Welche Header
`DownloadManager` sonst setzt, ist **nicht geprüft**. Der Rechner, der antwortet, sieht die IP-Adresse des Geräts.
Ob Hugging Face die Adresse weiterleitet, ist hier nicht gemessen. Ob das Formular die IP-Adresse als erhoben zählt,
ist **offen**. Maßstab: [10787469](https://support.google.com/googleplay/android-developer/answer/10787469).

**Stimmmodell für „Dialog freistellen plus“.** Erst nach dem Tipp auf „Laden“ und der Bestätigung im Klang-Blatt
(`viewer/video/sound/VideoSoundSheet.kt` `confirmDownload`, `VideoSoundEngine.downloadIsolationModel`). Einziger
Aufrufer von `DialogModel.download`. Ordo öffnet selbst
`https://github.com/Rikorose/DeepFilterNet/raw/7b14b895fe7fc42cab72b4a4c1e49c982bd6404b/models/DeepFilterNet3_onnx.tar.gz`
(`viewer/video/sound/DialogModel.kt`, 7 983 136 Bytes, `HttpURLConnection`, SHA-256). Ordo setzt keinen `User-Agent`.
Android setzt für `HttpURLConnection` den Standard-`User-Agent` aus `http.agent`
(`RuntimeInit.getDefaultUserAgent` im AOSP-Hauptzweig, Stand der gelesenen Quelle: Android-Version, auf
Release-Geräten das Gerätemodell, und der Build-Name). Die IP-Adresse sieht der Rechner, der antwortet.
`HttpURLConnection` folgt Weiterleitungen, solange man das nicht abschaltet; `DialogModel` schaltet es nicht ab.
Wohin GitHub diese `/raw/`-Adresse weiterleitet, ist hier nicht gemessen. Ob das Formular das als Erhebung zählt,
ist **offen** (dieselbe Hilfe-Seite). Danach liegt die Datei unter `filesDir/models` und läuft auf dem Gerät.

**Auf Fernseher abspielen.** Zwei Schritte, nicht einer.

1. Der Nutzer öffnet die Auswahl: in Ordo Musik das Menü `actionCast` (`viewer/audio/AudioPlayerActivity.kt`
   `showCastChooser`), in Ordo Video derselbe Menüpunkt (`viewer/video/VideoPlayerActivity.kt`), oder der Chip, solange
   schon etwas auf dem Fernseher läuft. `CastChooserSheet.onStart` ruft `CastDiscovery.start()` auf. Das ist der einzige
   Aufrufer. Die Suche läuft per mDNS nach `_googlecast._tcp` (`player/cast/CastDiscovery.kt`; das System macht das
   Multicast, Ordo hält keinen Multicast-Lock). Beim Öffnen des Players startet sie nicht.
2. Erst der Tipp auf einen Fernseher ruft `connect` auf (`player/cast/CastManager.kt` oder
   `viewer/video/cast/VideoCastSession.kt`). Dann TLS auf Port 8009 mit Gerätezertifikat (`CastClient.connect`). Der
   lokale HTTP-Server startet erst danach: `CastFileServer(localAddress, InetAddress.getByName(target.host))` in beiden
   Aufrufern, die Client-Adresse ist dort gesetzt. Er antwortet nur dieser Adresse, unverschlüsselt, unter einem
   zufälligen Pfad, und nur solange die Wiedergabe läuft. Musik: die Datei und, wenn vorhanden, das Cover als JPEG
   (`CastFileServer.serve`, `CastManager`). Video: die Datei und die Untertitel (`serveAll`, `VideoCastSession`).
   Über die Cast-Verbindung gehen bei Musik Titel (fehlt einer, der Dateiname), Interpret, Album, Album-Interpret und
   Titelnummer, soweit die Datei sie hat, und die Abspielposition (`CastProtocol.load`). Bei Video Titel, Untertitelname
   und Sprache, und die Abspielposition (`VideoCastProtocol.load`). Die Lautstärke geht mit, wenn der Nutzer sie ändert
   (`CastProtocol.setVolume`). Keine weiteren Dateien. Empfänger ist der Fernseher im eigenen Netz, nicht der Entwickler.
   Ob das Formular das als Erhebung zählt, ist **offen** (dieselbe Hilfe-Seite).

**SMB-Suche.** Die Zeile zum SMB-Client oben gilt, sobald der Nutzer einen Server eingetragen hat. Davor, wenn er
„Computer im LAN“ öffnet (`storage/AddLanSmbServerViewModel.kt` legt `LanSmbServerListLiveData` an, die Suche startet
in `init`), fragt Ordo jede Adresse des eigenen Subnetzes per NetBIOS-Name, und zusätzlich die Computer-Browser-Liste
über `smb://` (`storage/LanSmbServerListLiveData.kt`, die WLAN-Adresse aus `util/InetAddressExtensions.kt`). Das letzte
Oktett läuft von 0 bis 255, nur bei einer privaten IPv4-Adresse. Es gehen keine Dateiinhalte und nichts an den
Entwickler. Ob das Formular die Anfragen zählt, ist **offen**.

**Bewerten, Teilen, Rückmeldung.** Einstellungen öffnet die Play-Seite (Store-App, sonst der Browser), die
Teilen-Auswahl oder ein neues GitHub-Issue (`about/RateOrdo.kt` `reportIssue`). Die Issue-Adresse trägt Ordo vorher mit
App-Version, Hersteller, Modell und Android-Version ein (`Build.MANUFACTURER`, `Build.MODEL`, `Build.VERSION.RELEASE`).
Keine Dateinamen, keine Konten. Der Nutzer tippt selbst, die fremde App oder der Browser überträgt. Ordo öffnet diese
Verbindung nicht selbst. Ob die Konsole Hersteller, Modell und Android-Version als Geräte-ID wertet, ist an derselben
Hilfe-Seite **offen**. Die Datenschutzerklärung nennt diese Angaben.

**Keine Analyse, keine Werbung, kein Absturzbericht.** In `app/build.gradle`, `llm/build.gradle`,
`ffmpeg/build.gradle` und `build.gradle` steht keine Abhängigkeit mit `firebase`, `crashlytics`, `sentry`,
`bugsnag`, `analytics`, `admob`, `appcenter` oder `acra`. Einen `FirebaseInitProvider` entfernt das Manifest
(`tools:node="remove"`). Die Lizenzanzeige zeigt lokales HTML (`ui/LicensesDialogExtensions.kt`,
`loadDataWithBaseURL(null, …)`). Die eingebauten Links tragen `target="_blank"`. Ein Tipp öffnet eine andere App
(`onCreateWindow` gibt `false` zurück, `startActivitySafe` mit `ACTION_VIEW`). Die WebView lädt die fremde Seite nicht.
`res/raw/licenses.xml` enthält kein `href`. Die Lizenztexte kommen als Klartext aus der Bibliothek
(`de.psdev.licensesdialog` `License.getSummaryText`). `app/SystemServices.kt` legt `okHttpClient` an; benutzt wird er
vom WebDAV-Client (`provider/webdav/client/Client.kt`), nicht von der Lizenzanzeige.

**KI-Befehle.** Das Sprachmodell läuft auf dem Gerät (`llm/`, llama.cpp). Befehle und Dateinamen werden nur dort
verarbeitet und fallen damit nicht unter „Erheben“.

**Adresse zu Foto-Koordinaten.** Ordo fragt den Android-Geocoder nur nach dem Tipp auf „Adresse anzeigen“ in den Eigenschaften
(`fileproperties/FilePropertiesTabFragment.kt`). Den Versand der Koordinaten übernimmt der Systemdienst, meist an Google,
nicht Ordo. Ordo speichert die Adresse nicht. Ob das Formular das als Standort zählt, ist **offen** (dieselbe Hilfe-Seite).

## 3. Was Ordo auf dem Gerät speichert

Nicht anzugeben, hier nur zur Kontrolle:

- Einstellungen, Lesezeichen und eingetragene Server samt Passwörtern (SharedPreferences)
- Tresor: Dateien mit AES-256-GCM verschlüsselt, Schlüssel im Android Keystore; die Bildschirmsperre prüft Android,
  Ordo erfährt nur das Ergebnis. Geöffnete Tresor-Dateien werden beim Lesen im Speicher entschlüsselt
  (`vault/VaultProvider`), nie als Klartext-Kopie abgelegt; Sperren schließt jeden noch offenen Zugriff
- Papierkorb (30 Tage) und das KI-Modell (`CommandModel.file`, im App-Ordner)
- das Stimmmodell für „Dialog freistellen plus“ (`DialogModel.file`, unter `filesDir/models`)
- die gemessene Geschwindigkeit dieses Modells (SharedPreferences `video_dialog_model`, Schlüssel `rtf`, `DialogModel.kt`)
- der gespeicherte Zustand des KI-Modells (`CommandEngine.stateDir`, `noBackupFilesDir/llm-state`)
- Zertifikatsmerker der Cast-Geräte (SharedPreferences `cast_device_pins`, `player/cast/CastManager.kt`)
- SFTP-Hostschlüssel und selbstsignierte FTPS-Zertifikate (`noBackupFilesDir`, `provider/sftp/client/TofuHostKeyVerifier.kt`, `provider/ftp/client/TofuTrustManager.kt`)
- Zähler des Bewertungshinweises (SharedPreferences `rate_hint`, `about/RateOrdo.kt`)
- Vorschaubilder für die System-Dateiauswahl (JPEG im App-Cache `document-thumbnails`, `documents/OrdoDocumentsProvider.kt`)

Nichts davon geht in Cloud-Backups oder den Geräteumzug: `res/xml/data_extraction_rules.xml` (ab Android 12) und
`res/xml/backup_rules.xml` (bis Android 11) schließen Einstellungen, App-Dateien, Datenbanken und den externen App-Speicher aus.

## 4. Keine Käufe

Ordo ist ganz kostenlos: kein In-App-Kauf, kein Abo, keine Werbung. Im Code steht keine Abrechnungs-Bibliothek und
keine Berechtigung `com.android.vending.BILLING`. Zahlungs- und Kaufdaten gibt es darum nicht anzugeben.

## 5. Altersfreigabe (IARC-Fragebogen)

Google nennt die einzelnen Fragen nicht öffentlich ([Hilfe](https://support.google.com/googleplay/android-developer/answer/9859655)).
Die Antworten stehen deshalb je Themenbereich; den genauen Wortlaut zeigt erst die Console. Kategorie: die
allgemeine für Dienstprogramme und andere Apps (kein Spiel, keine soziale App).

| Thema | Antwort | Grund |
| --- | --- | --- |
| Gewalt, Angst, Horror | Nein | Ordo enthält keine solchen Inhalte |
| Sexualität, Nacktheit | Nein | Ordo zeigt nur die eigenen Dateien des Nutzers, keine eigenen Inhalte |
| Schimpfwörter, derbe Sprache | Nein | Alle Texte stehen in `res/values*/` |
| Drogen, Alkohol, Tabak | Nein | – |
| Glücksspiel, echt oder simuliert | Nein | – |
| Nutzer können miteinander kommunizieren oder Inhalte austauschen | Nein | Kein Chat, keine Konten, keine Profile. Server, FTP-Server und „Auf Fernseher abspielen“ verbinden nur Geräte, die der Nutzer selbst wählt |
| Standort wird geteilt | Nein für den Austausch mit anderen Nutzern | Keine Standort-Berechtigung. Die Adresssuche schickt Koordinaten über den Systemdienst; ob Data safety das als Standort zählt, ist in Abschnitt 2 offen |
| Digitale Käufe | Nein | Ordo ist ganz kostenlos, ohne In-App-Kauf |
| Uneingeschränkter Internetzugang (Browser) | Nein | Kein Browser; die einzige WebView zeigt lokales HTML |

Erwartet: niedrigste Stufe (zum Beispiel USK 0, PEGI 3). Das vergibt erst IARC.

## 6. Weitere Angaben unter „App-Inhalte“

- Werbung: Nein.
- Konten, Gesundheit, Finanzfunktionen, Nachrichten, Behörde: trifft nicht zu.
- Berechtigungen und Vordergrunddienste: Texte in [PLAY-BERECHTIGUNGEN.md](PLAY-BERECHTIGUNGEN.md).

Diese Antworten sind aus dem Code abgeleitet, nicht von Google freigegeben. Vor dem Einreichen gegen den Code des
Release-Stands halten.
