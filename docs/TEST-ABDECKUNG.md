# Testabdeckung

Kover misst die JVM-Zeilendeckung der lokalen Debug-Unit-Tests (`./gradlew :app:koverXmlReportDebug`). Der
Android-CI-Workflow prüft danach im `test`-Job mit `python3 utils/coverage-check.py` die Untergrenzen je Paket
(Unterpakete zählen mit); unterschreitet ein Paket seine Untergrenze, schlägt der Job fehl. Geräte- und
End-to-End-Tests fließen nicht in diese Messung ein.

Die Untergrenzen stehen im Skript und nicht als Kover-Regeln: Kover 0.9.11 kennt je Berichtsvariante nur einen
Filter, Paketfilter in mehreren Regeln überschreiben einander (der Bericht enthielt dann nur das letzte Paket).

Von der Instrumentierung ausgenommen sind `org.apache.ftpserver.*`, `org.apache.mina.*`,
`me.zhanghai.android.files.ftpserver.*`, `provider.root.*` und `provider.linux.*` (Begründung in `app/build.gradle`).

Messung vom 17.12.2026 (Branch integrate/1.1.3, ganze Suite, 2765 Tests, OpenJDK 21). Untergrenze =
`floor(Messwert) - 2` zum Zeitpunkt der Anhebung; `provider.common` und `trash` stehen noch auf älteren Grenzen.

| Paket | Zeilenabdeckung | Untergrenze |
| --- | ---: | ---: |
| `launcher` | 99,31 % | 97 % |
| `documents` | 93,63 % | 91 % |
| `provider.archive` | 92,86 % | 91 % |
| `backup` | 91,23 % | 89 % |
| `vault` | 90,14 % | 88 % |
| `ai` | 88,47 % | 86 % |
| `provider.common` | 85,66 % | 78 % |
| `trash` | 85,52 % | 85 % |
| `player` | 84,22 % | 82 % |
| `filejob` | 83,53 % | 81 % |
| `viewer` | 77,30 % | 75 % |

`filejob` gemessen am 09.12.2026 (Branch test/r107-filejob-jobs, ganze Suite). Robolectric-Tests lassen die Jobs
synchron auf echten temporären Ordnern laufen: Ein java.nio-Testdateisystem (`NioTestFileSystem`) ersetzt den
Linux-Provider mit nativem Code, und eine kleine Testnaht (`FileJob.prompts`, in der App immer `null`) beantwortet
die Konflikt- und Fehlerdialoge nach Skript. Der Testheap ist dafür auf 1 GB angehoben (`app/build.gradle`). Alle
übrigen Pakete liegen unter 15 % und sind überwiegend Oberfläche.

`viewer` gemessen am 17.12.2026 (Branch test/cov-viewer, ganze Suite). Robolectric-Tests öffnen den Videoplayer mit
echtem ExoPlayer (Ordner-Token, Tresor-Video, Tasten, Knöpfe, alle Sheets, Neuaufbau), die Musikbibliothek auf einem
MediaStore-Ersatz, den Musikplayer mit dem Klang-Sheet und die leere Videobibliothek. Dateiinhalte, Dateiinfos und
die Videoliste lesen über den Linux-Provider mit nativem Code und bleiben Gerätetests. Zweite Runde am selben Tag
(Branch test/cov-viewer2, ganze Suite, 2907 Tests): Bildbetrachter, Texteditor und Entpacken lesen echte Dateien über
`NioTestFileSystem`, der Tag-Editor schreibt die Fixture-Songs, Musikplayer, Warteschlange, Mini-Player und
Schlaf-Timer laufen gegen den echten `AudioPlaybackService` (über Robolectrics Bind-Service verbunden), dazu
Klang-Bilder, Equalizer-Kurve und Balance mit nativer Grafik, Video-Info und das Cast-Sheet. Dritte Runde am selben
Tag (Branch test/cov-viewer3, ganze Suite, 2993 Tests): Untertiteldateien auf echtem ExoPlayer (Zeichensatz,
Verzögerung, Geräuschbeschreibungen, Lesehilfe, Sheet), der Signalweg mit den Formaten, die Media3 meldet, und den
Messwerten, Profi-Spulen (Zoom, Einzelbild, A-B), Wischgesten und Fehlermeldungen des Videoplayers, Ton- und
Netzwerk-Sheet, die Videositzung über einen echten MediaController, der Videoplayer auf `NioTestFileSystem`-Dateien
(Weiterschauen, Video-Info, Löschen), Playlists der Musikbibliothek, Seekbar und Cover-Gesten des Musikplayers sowie
Zeichenansichten mit nativer Grafik. Offen bleiben die GL-Bildeffekte (`viewer/video/picture`, auch die
Pipeline-Entscheidung, die echte Videospuren braucht), Cast mit einem echten Empfänger, die Videobibliothek mit
Einträgen (sie liest Dateiinfos über den Linux-Provider), Löschen und Bearbeiten von Linux-Pfaden und der PDF-Renderer
(auf der JVM nicht verfügbar).

`launcher` gemessen am 17.12.2026 (Branch test/cov-launcher, ganze Suite). Robolectric-Tests schalten die
Icon-Aliase über den echten Komponentenstatus, prüfen den verzögerten Farbwechsel von Ordos eigenem Icon bis zum
Hintergrund (ProcessLifecycleOwner), eine vom System verweigerte Umschaltung und die Long-Press-Einträge.

`ai` gemessen am 17.12.2026 (Branch test/cov-ai, ganze Suite). Robolectric-Tests öffnen das Befehls-Sheet auf einer
echten Activity: vorgegebene Pläne bis Vorschau, Ausführen und Rückgängig, Filter-Chips, Rückfragen, Ablehnungen und
die Ergebnisliste; Modellantworten kommen wie bei DebugAiActivity von außen. Der Download läuft gegen Robolectrics
DownloadManager, das fertige Modell ist eine Sparse-Datei mit gespeichertem Prüfstempel. Ohne llama.cpp auf der JVM
bleiben Laden und Antworten des Modells sowie die Zeichenansichten (AuroraView, Teile von AiOrbView) Gerätetests.

## Bekannte Lücken

- `ai`: Der lokale Modellaufruf (llama.cpp, gespeicherter Prompt-Zustand) und die Zeichenansichten brauchen
  weiterhin Gerätetests.
- `filejob`: Kopieren, Verschieben (auch auf ein zweites Volume, also Kopieren und Löschen), Löschen, Umbenennen,
  Anlegen, Speichern, Schreiben, Rechte, Besitzer, Gruppe, SELinux-Kontext, Tresor und Papierkorb (Zurücklegen,
  Löschen in den Papierkorb) laufen auf echten Dateien, mit jeder Antwort der Dialoge (Überspringen, Ersetzen,
  Umbenennen, Zusammenführen, „für alle“, Wiederholen, Abbrechen) und mit Abbruch mitten in einer Datei. Dazu
  kommen die beiden Dialoge selbst und der Service (Worker, Abbruch aus der Benachrichtigung, Zeitlimit) sowie die
  ausgelagerten Regeln (Duplikatnamen, Zip-Slip, Grenzen der Wiederherstellung, atomisches Schreiben). Offen
  bleiben Archive packen und entpacken, Sicherung und Wiederherstellung (libarchive ist nativ, `Os` braucht echte
  Dateideskriptoren), Öffnen und Teilen über den FileProvider und das Schreiben externer Textdateien; das sind
  die fehlenden gut 37 %. Zwei gefundene Fehler stehen als `@Ignore`-Tests im Code: Ein im Konfliktdialog
  umbenannter Ordner bleibt leer, sein Inhalt landet im alten Ordner (`ConflictFileJobTest`), und
  `Path.createDirectories()` scheitert, sobald mehr als eine Ordnerebene fehlt (`RestoreFileJobTest`).
- `trash`: Robolectric-Tests prüfen Liste, Ablauf-Bereinigung, Zusammenfassung und Bildschirm auf echten Dateien in
  einem temporären Ordner (mockk bildet ihn für `Trash.rootOf` auf `/storage/emulated/0` ab). `moveToTrash` und
  das Zurücklegen laufen über den Linux-Dateisystem-Provider mit nativem Code und bleiben Geräte-Tests.
- `vault`: Robolectric-Tests laufen mit dem echten Tink-Schlüsselbund; der Android Keystore ist durch einen
  In-Memory-Ersatz (`testing/RobolectricApp.kt`) vertreten. Offen: das erfolgreiche Öffnen über den
  Proxy-Dateideskriptor (Robolectric hat keine App-FUSE-Brücke), Biometrie-Erfolg und Video-Abspielen.
- `backup`: Formular, Prüfung, Picker-Ergebnisse und alle Status-Ansichten sind über Robolectric abgedeckt. Die in
  `FileJobs` liegenden vollständigen Sicherungs- und Wiederherstellungsabläufe sowie USB-/SD-Erkennung mit echten
  Laufwerken fehlen.
- `ftpserver`: `ProviderFtpFile` läuft in Unit-Tests gegen ein echtes temporäres Dateisystem. Service,
  Benachrichtigung, Tile, Netzwerkadresse und laufender FTP-Listener brauchen Android-/Netzwerktests.
- `provider.common`: Die atomaren Fremdprovider-Helfer sind teilweise abgedeckt; Channels, Watch-Service,
  Pfadimplementierungen und providerabhängige Fehlerpfade sind weitgehend offen.

Der HTML-Bericht entsteht mit `./gradlew :app:koverHtmlReportDebug` unter
`app/build/reports/kover/debug/html`. Der XML-Bericht liegt unter
`app/build/reports/kover/debug/report.xml`.

`player` gemessen am 17.12.2026 (Branch test/cov-player, ganze Suite). Robolectric-Tests starten den
Wiedergabedienst und prüfen Warteschlange, Modi, Sleep-Timer, Hörbuch-Fortsetzung und welche Controller die
Warteschlange ändern dürfen; ein WAV über einen Content-Provider spielt dabei echt (Kopfhörer ab und wieder an,
Ausblenden beim Pausieren). Dazu Audiofokus, Plattform-Equalizer, das Kopfhörer-Sheet, Cast-Player und
Geräte-Suche. Offen bleiben vor allem der Cast-Verbindungsaufbau mit echter Geräteprüfung (`CastManager`),
`PathDataSource` über den Linux-Provider mit nativem Code und die Bit-perfekt-Ausgabe an einem USB-DAC.
