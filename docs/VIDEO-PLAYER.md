# Ordos Video-Player – Phase 1

Stand: 19.11.2026. Dieser Stand beschreibt den Code, nicht einen Gerätetest. Plan und Quellen:
`ordo-team/VIDEO-PLAN.md` (Abschnitte 3 und 4, Phase 1).

## Öffnen

Ein Video aus der Dateiliste (`MimeType.isVideo`) öffnet `viewer/video/VideoPlayerActivity`. Die Warteschlange sind
die Videos desselben Ordners in der sichtbaren Reihenfolge, ab dem angetippten; bei mehr als 1000 ein Fenster um ihn
(`audioQueue`, wie beim Musik-Player). Sie reist nicht im Intent: `AudioQueueRequests` hält sie im Prozess, der Intent
trägt nur ein Token (dieselbe Klasse wie bei der Musik, nicht verallgemeinert: kleinerer Diff). Das Token bleibt
gültig, bis der Player sich schließt, damit eine neu aufgebaute Activity es wiederfindet; nach Prozessende bleibt nur
das Video aus dem Instanzzustand. Verknüpfungen (`OpenFileActivity`) öffnen eine Warteschlange mit diesem einen Video.
Videos in Archiven gehen wie bisher über `FileJobService.open` an andere Apps; „Öffnen mit“ bietet weiter alle Apps an.

Die Activity ist für `video/*` exportiert. Von anderen Apps spielt sie nur eine `content://`-URI mit Lese-Grant, nie
eine von Ordos eigenen Providern; `file://` und Pfad-Extras werden abgelehnt (Hinweis und Schließen). Ein `content://`-Video startet
mit dem letzten Teil der URI als Titel; den echten Dateinamen fragt Ordo danach im Hintergrund bei der fremden App ab
(nie auf dem Haupt-Thread, das laufende Video zuerst, Schluss mit dem Bildschirm) und setzt ihn ins `MediaItem`, also in
Titelzeile, Video-Infos, Benachrichtigung und Warteschlange.

## Wiedergabe

Die Activity besitzt ihren `ExoPlayer` (kein Dienst in Phase 1) und eine `MediaSession` mit der ID `video.<UUID>` (die
Musik-Session im selben Prozess hat die Standard-ID; zwei Player-Bildschirme können sich beim Wechsel überschneiden):
Medientasten und `dumpsys media_session`. Controller dürfen spielen und spulen, aber keine eigenen Einträge setzen
(`onAddMediaItems` schlägt fehl), sonst ginge die Startregel unten verloren. Audiofokus übernimmt
ExoPlayer (`setAudioAttributes(…, true)`, Inhaltstyp Film), abgezogene Kopfhörer pausieren
(`setHandleAudioBecomingNoisy`), `WAKE_MODE_NETWORK` wie bei der Musik. Gelesen wird über `PathDataSource`: lokaler
Speicher, SD-Karte, SMB, SFTP, WebDAV, FTP; `content://` über Media3. `onStop` sichert die Position und pausiert
(außer bei „Nur Ton“, siehe Phase 3).

`PlayerView` mit `surface_view`, ohne Media3-Steuerung (`use_controller="false"`): Media3s `DefaultTimeBar` springt
schon beim Antippen und bricht die Hausregel. Drehen und Größenänderung bauen die Activity nicht neu
(`configChanges`). Auf dem Handy (kleinste Breite unter 600 dp) folgt die Ausrichtung dem Video (`sensorLandscape`
für breite, `sensorPortrait` für hohe Filme), bis der Knopf „Bildschirm drehen“ sie umstellt; auf Tablets gibt es den
Knopf nicht.

## Bedienung

- Oben Zurück, Dateiname, Streamen, Untertitel und ⋮. ⋮ öffnet das Blatt „Mehr“ (`VideoMoreSheet`): Klang-Karten wie im
  Musik-Player, gruppiert nach „Bild und Ton“ (Klang, Tonspur, Untertitel, Bild anpassen, Bildverbesserung mit Schalter,
  Signalweg), „Wiedergabe“ (Wiedergabetempo, Kapitel, Einzelbild, A-B-Schleife, Schlaf-Timer, Bild-in-Bild) und „Datei“
  (Videoinfos, Standbild speichern, „Mit anderer App öffnen“, „Löschen“ für eigene Dateien, mit derselben Frage wie in
  der Dateiliste: Papierkorb oder endgültig); auf breiten Blättern (Tablet) stehen die Karten in zwei
  Spalten (`MasonryLayout`, ab 320 dp je Karte). Was es nicht gibt (keine Kapitel, kein Bild-in-Bild, Tresor-Video),
  fehlt auch dort. Alle Blätter des Players nutzen dasselbe Gerüst `KlangSheet` (Griff, Kopfzeile mit Akzent-Symbol
  und Schließen, Karten, gleich breite Auswahlknöpfe in ausgewogenen Reihen, keine Fensteranimation ohne Bewegung);
  Tempo und Schlaf-Timer zeigen die Bilder des Musik-Klangblatts (Pendel, Mondbogen). Mitte −10 s · Abspielen/Pause · +10 s. Unten Zeit (Tippen wechselt zur Restzeit) · `PlayerSeekSlider`
  (Tippen springt an die Stelle, Wischen nicht; 150 ms still halten greift zum Ziehen) · Dauer, darunter Tempo, Bildformat, Sperre, Drehen (Handy), vorheriges und
  nächstes Video.
- Größen kommen aus den Musik-Player-Maßen (`audio_player_*`), die auf Tablets schon wachsen (Play 88 dp, sonst
  56–64 dp); jede Taste hat mindestens 48 × 48 dp. Eine eigene `layout-sw600dp`-Datei braucht es dafür nicht.
- Die Leiste blendet nach 4 s aus, solange das Video läuft; pausiert, nach einem Fehler oder mit TalkBack bleibt sie.
  Mit ihr kommen und gehen die Systemleisten (immersiv, `BEHAVIOR_DEFAULT`: ab Android 12 geht die Zurück-Geste bei
  versteckten Leisten beim ersten Wisch durch; das frühere `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE` brauchte zwei,
  gemessen auf dem Pixel 11 Pro XL, Android 16, 19.11.2026).
- Tippen aufs Bild zeigt oder verbirgt die Leiste (nach 300 ms, dem Doppeltipp-Fenster). Doppeltipp im linken 28-%-
  Streifen springt 10 s zurück, im rechten 10 s vor, jeder weitere schnelle Tipp 10 s mehr (Anzeige „+20 s“); in der
  Mitte Abspielen/Pause (mpv-android-Zonen). Rechts-nach-links spiegelt die Seiten wie den Regler.
- Tempo im Blatt mit Chips 0,5 · 0,75 · 1 · 1,25 · 1,5 · 2, Tonhöhe bleibt. Bildformat zyklisch Einpassen → Füllen →
  Strecken, kurz eingeblendet und als Zustand des Knopfs angesagt.
- Sperre: alles verschwindet bis auf „Zum Entsperren halten“; 600 ms halten entsperrt, TalkBack entsperrt per
  Doppeltipp (Aktion „Entsperren“). Gesperrt springt kein Tipp.
- Fehler: ruhige Meldung mit Grund (Format, beschädigt, nicht lesbar, sonst allgemein, nach Media3-Fehlercode) und
  „Mit anderer App öffnen“; die mittleren Tasten (−10 s, Abspielen, +10 s) treten solange zur Seite, damit sie den
  Knopf nie verdecken. Weiter/Zurück versucht das nächste Video.
- Titel ist der Dateiname ohne Endung, wie in der Sammlung.
- **Am Ende** (Wunsch des Besitzers, 19.11.2026): standardmäßig geht es nicht automatisch weiter. Das Bild bleibt auf
  dem letzten Bild stehen (`pauseAtEndOfMediaItems`), mittig „Nochmal ansehen“ und, wenn es eines gibt, „Nächstes
  Video“; die mittleren Tasten treten zur Seite. Zurück/Weiter in der Leiste wirken weiter von Hand.
- **Wiederholen-Taste** (`VideoRepeatMode`, getestet in `VideoFormatsTest`): Am Ende anhalten (`repeat`, gedimmt) →
  Dieses Video wiederholen (`repeat_one`) → Automatisch weiter (`playlist_play`, spielt den Ordner durch) → von vorn.
  Für alle Videos gemerkt (SharedPreferences `video_settings`), Zustand für TalkBack, kurzer Hinweis mit dem Namen. Beim
  Wiederholen eines Videos wird seine Stelle nie als „fertig“ gelöscht, auch wenn es am Ende vorbeiläuft.
- **Formate, die das Gerät nicht kann:** Kann ein Decoder nicht starten, meldet Media3 oft nur „Unexpected runtime
  error“ (W90, Unisoc, Android 16, HEVC 10-Bit, 19.11.2026). Darum liest die Meldung die Ursachenkette
  (`DecoderInitializationException`, `MediaCodecDecoderException`, `MediaCodec.CodecException`) und die Videospur
  (MIME-Typ, RFC-6381-Codecs, Bittiefe) und sagt genau „Dieses Gerät kann dieses Videoformat (HEVC 10-Bit) nicht
  abspielen.“, mit „Mit anderer App öffnen“.
- **Tonspur ohne Decoder** (AC3 auf dem W90 lief stumm): `onTracksChanged` sieht eine gewählte oder einzige
  Tonspur, die das Gerät nicht dekodieren kann; dann steht oben 6 s lang ruhig „Tonspur Dolby Digital (AC3) wird auf
  diesem Gerät nicht unterstützt.“ (AC3, E-AC3, DTS, TrueHD, AC-4 mit Namen). Gibt es eine abspielbare andere
  Tonspur, wird sie gewählt und der Hinweis sagt das. Das Video läuft weiter. Seit dem FFmpeg-Ton (unten) dekodiert
  Ordo AC3, E-AC3, DTS und TrueHD selbst; der Hinweis bleibt für AC-4 und alles andere, was weder Gerät noch FFmpeg
  kann.
- **Wischgesten** (Phase 4 vorgezogen, `VideoGestures`, getestet in `VideoGesturesTest`): Ein Wisch beginnt erst nach
  2× Touch-Slop und nur entlang einer klaren Achse (|dy| > 2·|dx| bzw. umgekehrt). Senkrecht links: Helligkeit nur
  dieses Fensters (`screenBrightness`, keine Berechtigung, mindestens 1 %, zurück auf die des Systems in `onStop`);
  senkrecht rechts: Medienlautstärke über `setStreamVolume` ohne System-Regler (nicht bei fester Lautstärke); 60 % der
  Höhe entsprechen 0–100 %, Haptik bei 0 und 100 %. Waagrecht: Vorschau „12:40 · +0:30“, volle Breite = 2:30
  (mpv-android), gekappt auf die Videolänge, gesprungen wird erst beim Loslassen; zurück nahe dem Start bricht ab.
  400 ms still halten: 2× bis zum Loslassen, dann das vorige Tempo. Jeder Wert steht in der Hinweis-Pille. Wie die
  Doppeltipps beginnen sie nie in den System-Gestenzonen oder dem oberen 5-%-Streifen; gesperrt und mit TalkBack gibt
  es keine. Einzeln abschalten (Plan P4 Ziel 9) gibt es noch nicht.

**Gesten und Systemnavigation:** keine `setSystemGestureExclusionRects`. `VideoControls.isInGestureArea` verwirft jede
Berührung, die in `systemGestures`/`mandatorySystemGestures` links, rechts oder unten oder oberhalb von
max(Statusleiste, 5 % der Höhe) beginnt: Sie zählt nie als Doppeltipp, ein Tippen dort blendet nur die Leiste ein oder
aus. Die untere Leiste sitzt über dem `navigationBars`-Inset plus 8 dp.

**TalkBack:** Jede Taste hat eine Beschreibung, Abspielen/Pause wechselt sie, Tempo, Bildformat und Sperre haben einen
Zustand, der Regler sagt „x von y“. Die Bildfläche hat die Aktionen „10 Sekunden zurück/vor“ und „Steuerung zeigen“.

**Bewegung:** Ein-/Ausblenden und Hinweise nur bei `Motion.any`, sonst sofort.

## Weiter, wo du warst

`VideoResumeStore` (eigene SharedPreferences `video_resume`): Schlüssel Pfad + Größe + Änderungszeit, Wert Position und
Speicherzeit. Höchstens 300 Einträge, die ältesten fliegen; unter 10 s, über 95 % oder mit weniger als 10 s Rest wird
der Eintrag gelöscht. „Weiterschauen“ prüft dieselbe Regel beim Lesen noch einmal mit der Länge aus MediaStore (nie
„Noch 0:01“).
Geschrieben wird alle 5 s während der Wiedergabe, bei `onStop` und beim Wechsel zum nächsten Video; `content://`
anderer Apps wird nie gemerkt. Beim Öffnen erscheint eine Pille „Weiter bei 0:41“ (bis 5 s Wiedergabe, pausiert bleibt sie); Tippen springt dorthin,
sonst beginnt das Video vorn. Getestet in `VideoResumeStoreTest` (Schlüssel, Kappung, 95-%-Regel) und
`VideoControlsTest` (Tipp-Zonen, Gestenränder).

## Ordo Video (eigenes App-Symbol)

Wie Ordo Musik: `BuiltInApp.VIDEO` mit `launcher.VideoAlias` (Blau, handgeschrieben) und sieben Farben aus
`utils/launcher-icon-colors.py`; alle Aliasse im Manifest aus, nur der Schalter unter Einstellungen › Eingebaute Apps
schaltet sie ein. Symbol: Material Symbols `play_circle` (gefüllt, Skala 0,62 wie die Note der Musik, von codex
gewählt) auf derselben Farbfläche, zugleich Monochrom-Ebene. `VideoLauncherActivity` läuft in eigener Aufgabe
(`taskAffinity` `me.zhanghai.android.files.video`, `documentLaunchMode=intoExisting`); der Player bleibt darin.

Die Sammlung: oben „Weiterschauen“ (die gemerkten Stellen aus `VideoResumeStore`, zuletzt gesehen zuerst, höchstens 20,
als waagrechte Kartenreihe mit Fortschrittsbalken und „Noch 0:41“), darunter „Alle Videos“ aus MediaStore (alle
Speicher, nur vorhandene Dateien, versteckte nur bei „Versteckte Dateien zeigen“), neueste zuerst, als Raster mit
16:9-Vorschau und Laufzeit in der Ecke; ohne Vorschau (kaputte Datei) steht ein ruhiges Video-Symbol mittig. Kamera-
Namen (`VID_`, `PXL_`, `IMG_`, `MVIMG_` oder Samsungs `JJJJMMTT_hhmmss`) heißen nach ihrem Zeitpunkt, z. B.
„18. Nov. · 14:19“ in der Gerätesprache; TalkBack nennt zusätzlich den echten Namen. Die Liste blendet oben und unten
über 55 dp weich aus wie die Musiksammlung. Eine Chip-Reihe filtert nach Ordner (Reihenfolge nach neuestem Video; ab zwei
Ordnern sichtbar). Spalten: etwa 180 dp je Spalte, mindestens zwei; ab 600 dp so breit wie der Inhalt der
Musiksammlung (`musicContentWidthDp`). Vorschauen kommen von der Plattform (`ContentResolver.loadThumbnail` ab
Android 10, darunter `ThumbnailUtils.createVideoThumbnail`) in einen Speicher-Cache. Ohne Speicherzugriff dieselbe
Bitte mit Knopf wie in der Musik, ohne Videos ein ruhiger Hinweis. Ein Tipp spielt das Video mit seinem Ordner (nach
Namen sortiert) als Warteschlange; aus „Weiterschauen“ springt der Player gleich an die Stelle (`EXTRA_RESUME`, nur
zusammen mit Ordos Token wirksam). Logik ohne Android in `VideoLibrary`, getestet in `VideoLibraryTest`.

## Serien, Gesehen, Suche, Auswahl (Bibliothek Pro)

- **Serien:** `library/VideoEpisodes` liest Folgen aus Datei- und Ordnernamen: `S01E02`/`s2e10`/`S01.E03`, `1x02`
  (nicht `1920x1080`, nicht `10x264`), „Folge 3“, „Episode 9“, „Ep. 4“, „E03“, „Teil 2“ (mit „Staffel 2“/„Season 2“/
  „S2“ im Namen oder im Ordner), Fansub-Anime „[Gruppe] Name - 03“ (mindestens zwei Ziffern, keine Auflösung wie
  720). Staffelordner „Staffel 1“, „Season_02“, „S3“; „Specials“/„OVA“ sind Staffel 0. Fehlt der Serienname vor der
  Nummer, gilt der Ordner (über dem Staffelordner). Eine Serie braucht mindestens zwei Folgen. Getestet mit 56 Namen
  in `VideoEpisodesTest` (gebaut von GitHub Copilot, Regeln nach einer Prüfung durch agy/Gemini nachgeschärft).
- **Regale** (`library/VideoShelves`, getestet in `VideoShelvesTest`): Weiterschauen, Serien (Karte → eigene Seite
  mit Staffeln und Folgen), Filme (über 40 min, in keiner Serie), Kürzlich hinzugefügt (30 Tage, höchstens 20), dann
  die Ordner-Chips und alle Videos. Eine Folge spielt mit ihrer Staffel als Warteschlange: mit „Automatisch weiter“
  läuft die Staffel durch. Ist die zuletzt gesehene Folge einer Serie fertig, bietet „Weiterschauen“ die nächste an
  („Als Nächstes · S1 F3“), außer eine Folge der Serie hat schon eine gemerkte Stelle.
- **Gesehen** (`library/VideoWatchedStore`, SharedPreferences `video_watched`, Schlüssel Pfad + Größe): der Player
  markiert bei 95 % oder weniger als 10 s Rest (nicht bei „Keine Stellen merken“ und nicht beim Wiederholen eines
  Videos), von Hand über die Auswahl. Jede Karte zeigt ihren Fortschritt, gesehene einen vollen Balken, nie
  begonnene einen Punkt in der Akzentfarbe; ⋮ › „Nur ungesehene“ filtert. Eine Stelle, die älter ist als die
  Gesehen-Marke, fällt aus „Weiterschauen“.
- **Suche** (Lupe): jedes Wort muss in Titel, Ordnername oder Serienname stehen, Groß-/Kleinschreibung und Akzente
  egal („lowenzahn“ findet „Löwenzahn“).
- **Auswahl:** Langes Drücken wählt aus (TalkBack-Aktion „Auswählen“), danach wählt jeder Tipp. Oben: Abspielen (die
  Auswahl als Warteschlange), Teilen, In den Papierkorb (mit Rückfrage; ist der Papierkorb aus oder kann ein gewähltes
  Video nicht dorthin: „Löschen“ mit
  Hinweis), Als gesehen/ungesehen markieren, In den Tresor (Rückfrage wie in der Dateiliste), Videoinfos (bei
  einem) und „Im Ordner zeigen“ (bei einem; Dateiliste im Elternordner, zur Datei gescrollt und ausgewählt). Zurück
  beendet erst die Auswahl, dann die Suche, dann die Serienseite.

## Tresor-Videos

Ein Video im Tresor öffnet sich (Tresor entsperrt) in Ordos Player, die Videos des Tresors sind die Warteschlange.
`vault/VaultVideos` streamt es über Tinks `newSeekableDecryptingChannel` (`VaultStore.openSeekable`) als Media3-
`DataSource`: entschlüsselt wird segmentweise im Speicher, kein Klartext auf dem Speicher (Bilder, PDFs und
andere Dateien lesen genauso über `vault/VaultProvider`). Lesen darf der Player nur Einträge, die der entsperrte Tresor freigegeben
hat; Sperren (auch nach 2 min im Hintergrund) und Prozessende nehmen die Freigabe zurück. Tresor-Videos bekommen
keine gemerkte Stelle, keine Gesehen-Marke, keine Vorschau und erscheinen nie in der Sammlung (MediaStore sieht den
Tresor nicht); der Player-Bildschirm ist dann `FLAG_SECURE` (keine Bildschirmfotos, leere Vorschau in „Zuletzt“),
„Mit anderer App öffnen“ fehlt. Verlässt man den Player, schließt er sich (wie der Tresor sich sperrt); darum startet nie Hintergrund-Ton,
Benachrichtigung oder Bild-im-Bild mit einem Tresor-Video. Der Dateiname verlässt den Tresor nicht: das Medien-Item
hat die ID `ordo-vault:///<id>` und den Titel „Tresor-Video“, kein Cover, das Format nur als MIME-Typ; MediaSession,
Sperrbildschirm, Benachrichtigungs-Listener und Bluetooth sehen nur das (Test `VaultVideosTest`).

## Gerätetest

`e2e/video-player.sh` (`--write`) prüft die Ziele 1–7 und 9 des Plans mit Clips aus `ffmpeg`;
`e2e/no-midword-breaks.sh` geht den Player, die Sperre und das Tempo-Blatt mit durch. Kopfhörer und Audiofokus
(Ziel 8) und TalkBack (Ziel 10) sind von Hand zu prüfen.

## Farbe

Alle Bildschirme von Ordo Musik und Ordo Video (Player, Sammlung, Tag-Editor, Klang-Blatt, ihre Einstellungsseite)
nehmen die Akzentfarbe aus dem Theme (`colorPrimary`/`colorOnPrimary` der Akzent-Overlays, deren Kontraste
`accent_colors.xml` hell und dunkel festlegt); fest eingebaut ist dort keine Akzentfarbe. Jede der beiden Apps hat in
ihren Einstellungen eine eigene Wahl „Farbe“: „Wie Ordo“ (Standard; folgt Ordos Akzent und, wenn eingeschaltet, den
Farben des Hintergrundbilds) oder einer von Ordos sechs Akzenten (`AccentPreference`, als `AppAccentPreference` mit
„Wie Ordo“ vorn) oder, ab Android 12, eine eigene Farbe (`CustomAccentPreference`, Zeile „Eigene Farbe“ darunter:
Farbpaare aus Combo Studio oder ein Hex-Code). Eine eigene Wahl gilt auch bei eingeschalteten Hintergrundbild-Farben,
denn sie ist ausdrücklich.
`CustomThemeHelper` legt das Overlay je Activity an (`AppAccentActivity`), Änderungen bauen die offenen Bildschirme
der App sofort neu auf. Die Auflösung (App-Wahl → wirksamer Akzent) ist in `AppAccentTest` getestet. Bewusst nicht
umgefärbt: die Cover-Farben des Musik-Players (Schalter „Farben aus dem Cover“), die Platzhalter-Cover, die neutralen
Schleier und Pillen über dem Video (Schwarz/Grau mit weißer Schrift). Ordo Videos Einstellungen öffnen sich über das
Zahnrad in seiner Sammlung, Ordo Musiks über sein Seitenmenü.

## Einstellungen von Ordo Video

Über das Zahnrad der Sammlung (`settings_video.xml`, Werte in `Settings.kt`, Bedeutung in `VideoPrefs`, getestet in
`VideoPrefsTest`). Nur Listen und Schalter, keine Regler; jede Zeile nennt ihren Wert.

- **Aussehen:** Farbe (siehe oben).
- **Wiedergabe:** Am Ende (dieselbe Einstellung wie die Wiederholen-Taste), Fortsetzen (Fragen mit Pille / Immer
  automatisch / Nie), Standard-Tempo (0,5–2×), Sprungweite Doppeltipp (5/10/15/30 s; gilt auch für die ±-Tasten,
  deren Symbol und TalkBack-Text; 15 s nutzt das schlichte Pfeilsymbol, weil Material Symbols kein replay_15 hat),
  Bildformat beim Start (Einpassen / Füllen / Strecken, wie die Taste), Ausrichtung (Nach Video / Wie System / Immer
  quer, nur Handy), Bildschirm bleibt an.
- **Gesten:** je ein Schalter für Helligkeit, Lautstärke, Spulen wischen, Doppeltipp spulen (aus: ein Tipp blendet nur
  die Leiste ein und aus, ohne 300 ms Wartezeit) und Halten für schneller; Tempo beim Halten (1,5/2/3×); Helligkeit
  merken (die zuletzt gewischte Helligkeit gilt beim nächsten Video und beim Zurückkehren).
- **Ton:** bevorzugte Tonspur-Sprache über `TrackSelectionParameters` (Gerätesprache, Original = Hauptspur, Deutsch,
  Englisch).
- **Untertitel:** bevorzugte Untertitel-Sprache (Gerätesprache, Deutsch, Englisch), Untertitel automatisch an.
- **Bibliothek:** Sortierung (Neueste / Name / Größe / Länge), Ansicht (Raster / Liste mit Vorschau links),
  „Weiterschauen“ anzeigen, Kameranamen lesbar, Ordner ausblenden (Auswahl aus allen Ordnern mit Videos, mit Anzahl).
- **Datenschutz:** „Weiterschauen“ löschen (mit Rückfrage), keine Stellen merken (dann auch kein Angebot zum
  Fortsetzen).

## Videoinfos

⋮ › „Videoinfos“ im Player und in der Sammlung „Videoinfos“ der Auswahl (ein Video lang drücken) öffnen ein Blatt statt der technischen
Dateieigenschaften: Titel (und echter Dateiname), Dauer, Auflösung mit Bildrate („1920 × 1080 · 30 fps“), HDR,
Video-Codec in Worten (H.264, HEVC 10-Bit, AV1 …), Bitrate, Tonspuren (Codec, Kanäle „5.1“, Sprache), Untertitel,
Größe, Ordner, Aufnahmedatum (aus der Datei, sonst Änderungsdatum). Im Player stammen die Spuren aus dem, was gerade
spielt (jede Quelle, auch SMB/SFTP und `content://`), in der Sammlung aus `MediaExtractor`. Langes Drücken auf eine
Zeile kopiert den Wert. Unten „Alle Dateidetails“ öffnet die bisherigen Eigenschaften für Besitzer, Rechte und
Prüfsummen; deren Reiter passen sich jetzt an (`tabMode="auto"`, schmalere Ränder, weiche Kante, wenn gescrollt werden
kann), auch für Audiodateien (dasselbe Fenster).

## Bild (`viewer/video/picture/`)

Quelle der Entscheidungen: `ordo-team/QUALITAET-PANEL.md`, Ideen 1–4. Logik ohne Android in `PicturePolicy` und
`SignalPath`, getestet in `PicturePolicyTest`.

- **Bildrate anpassen** (Einstellungen › Bild): Aus / Nur nahtlos (Standard) / Immer. „Nur nahtlos“ ist Media3s eigenes
  Verhalten (`Surface.setFrameRate` mit `ONLY_IF_SEAMLESS`, Bildrate × Tempo). „Immer“ schaltet Media3s Strategie aus und
  ruft ab API 31 selbst `setFrameRate(fps, FIXED_SOURCE, CHANGE_FRAME_RATE_ALWAYS)` mit der Bildrate der Datei (nicht
  × Tempo, sonst schaltet „Halten für 2×“ den Bildschirm jedes Mal um); auf API 30 gilt dann „nur nahtlos“. Beim
  Verlassen des Players, im Bild-im-Bild und bei neuer Oberfläche wird die eigene Rate zurückgenommen bzw. neu gesetzt
  (`FrameRateMatcher`). Wie lange der Bildschirm beim Umschalten schwarz wird, ist nicht gemessen.
- **Bildverbesserung** (Einstellungen › Bild: Aus / Ausgewogen (Standard) / Maximal; ⋮ › „Bildverbesserung“ zum
  Vergleichen): nur bei SDR ohne DRM, wenn das Video mindestens 1,15-fach vergrößert gezeigt wird. Dann
  `LanczosResample` (Media3, Radius 3) genau auf die Größe der Oberfläche und danach **ein** eigener Shader-Pass
  (`PictureShader`): Entbändern nach libplacebo (`pl_shader_deband`), Schärfen nach AMD FidelityFX CAS, Körnung und
  TPDF-Dither ±1 LSB. Ein Pass, weil Media3s SDR-Kette jeden Pass in 8 bit speichert. Wo das Entbändern eine glatte
  Fläche erkennt, wird nicht geschärft (CAS verstärkt sonst genau die Stufenkanten). Werte: Ausgewogen CAS 0,4, ein
  Schritt, Schwelle 3/1000, Körnung 2/1000; Maximal CAS 0,8, zwei Schritte, Schwelle 4/1000, Körnung 4/1000; Radius 16
  Quellpixel × Vergrößerung, höchstens 64.
- **Pipeline:** Media3 baut seine OpenGL-Kette nur beim Zurücksetzen des Renderers und behält sie danach
  (`MediaCodecVideoRenderer.onEnabled`). Darum wird vor `prepare()` entschieden (`PictureProbe`, `PicturePolicy.preEngage`):
  `MediaExtractor` liest bei lokalen Dateien und `content://` Größe, Drehung, Farbübertragung, Profil und PSSH des
  aktuellen und des nächsten Videos (höchstens 400 ms, je Datei gemerkt). Ist das erste Video SDR ohne DRM und wird
  es oder das nächste vergrößert (in einer der beiden Ausrichtungen), startet der Player mit der Kette (leere
  Effektliste, die echten Effekte folgen mit Spuren und Oberfläche); sonst ohne (HDR, Dolby Vision, große Videos
  gehen direkt vom Decoder auf den Bildschirm). Ohne Probe (SMB/SFTP/WebDAV/FTP/Archive, Zeitüberschreitung, HEVC
  Main 10 ohne Farbangabe), bei falscher Probe, beim Einschalten über ⋮ aus einem kettenlosen Start und bei einem
  späteren Video der Warteschlange, das als erstes vergrößert wird, setzt Ordo ersatzweise die Effekte und bereitet
  einmal neu vor (`stop()` + `prepare()`, Stelle bleibt); ein weiteres SDR-Video ohne Verbesserung bekommt eine leere Effektliste; ein HDR- oder
  DRM-Video danach baut den Bildschirm neu auf (`recreate()`), der wieder ohne Kette startet. Pausiert wird nach dem
  Umschalten an dieselbe Stelle gesprungen, damit das stehende Bild die neuen Effekte zeigt.
- **Ruckeln:** Meldet Media3 mehr als 2 verworfene Bilder pro Sekunde (in einem Block von mindestens 10), schaltet die
  Verbesserung für diesen Bildschirm ab, mit einem ruhigen Hinweis oben (einmal). Scheitert die GPU an der Kette
  (Fehler 7000/7001), versucht Ordo es bis zum nächsten Prozessstart nicht wieder.
- **Messen am Gerät:** `adb shell setprop log.tag.OrdoVideoPicture DEBUG`, Video neu öffnen, `adb logcat -s
  OrdoVideoPicture`: Entscheidung je Video, GPU-Zeit je Bild (nur mit Log, per `glFinish`) und alle 120 Bilder
  Mittel und Maximum. Wert bisher **nicht gemessen**.
- **Signalweg** (⋮ › „Signalweg“ und Knopf in „Videoinfos“): Bild: Decoder (Hardware/Software, Name), Format,
  Auflösung ein → aus (Lanczos oder vom Bildschirm skaliert), HDR-Art und ob der Bildschirm sie zeigt oder Android auf
  SDR umrechnet, Bildrate mit Bildschirm-Hz und Modus, aktive Stufen bzw. der Grund, warum nicht, verworfene Bilder.
  Ton: Format, Decoder (bei Durchreichen „keiner“), Klang-Stufen (im Video-Player bisher nur Tempo), Ausgabegerät (ab
  API 33 von Android, davor das wahrscheinlichste angeschlossene), Abtastrate gegen Androids Ausgaberate, Kanäle mit
  Abmischung oder System-Raumklang. „Unverfälscht“ steht nur, wenn nichts verändert. Aktualisiert sich jede Sekunde.
- **Bildtakt** (Zeile im Signalweg, `FramePacing`, getestet in `PictureMeasuresTest`): Abstände der von Media3
  geplanten Freigabezeiten je Bild (`VideoFrameMetadataListener`, schon auf das Vsync-Raster gelegt) geteilt durch die
  Vsync-Dauer der Anzeige, über die letzten 1200 Bilder, zurückgesetzt bei Sprung, neuem Video und Tempo. Teilt die
  Bildrate die Bildwiederholrate, steht „24 fps auf 120 Hz: 99,9 % gleichmäßig (5 Vsyncs je Bild)“, sonst
  „Pulldown 3:2“ mit Anteil und dem Anteil langer Bilder gegen den erwarteten (½ bei 3:2). Ab 48 Bildern. Das misst Ordos Planung; was das Panel wirklich zeigte, liest
  `e2e/video-picture.sh` aus `dumpsys SurfaceFlinger --latency`. Ziel nach `ordo-team/WISSENSCHAFT.md` §1.2.6: 24p auf
  120 Hz 99,9 % der Bilder genau 5 Vsyncs. Quellen: developer.android.com/media/optimize/performance/frame-rate (24p auf
  120 Hz ohne Pulldown); Chapiro, Atkins, Daly, ACM TOG 2019, doi:10.1145/3338696 (Judder hängt von der Helligkeit ab).
  **Nicht gemessen.** Debug-Log alle 240 Bilder: `pacing fps=… hz=… vsyncs={5=…}`.
- **Gamma an Raumlicht** (Einstellungen › Bild, experimentell, Standard aus; `AmbientGamma`, getestet in
  `PictureMeasuresTest`): ITU-R BT.2390-12 (03/2025), Abschnitt zu nicht genormten Umgebungen (BBC-Test, 21 Personen):
  γ_hell = γ_ref − 0,076 · log10(L_Umgebung / 5) für Umgebungen über 5 cd/m², γ_ref = 1,2 (Systemgamma nach BT.2100).
  Annahme, am Gerät zu kalibrieren: Lux des Lichtsensors → cd/m² über einen matten Raum mit 20 % Reflexion
  (L = E · 0,2 / π); volles Sonnenlicht (100 000 lx) ergibt so γ 0,96. Geglättet mit 5 s Zeitkonstante und höchstens 0,01 Gamma pro Sekunde (kein
  Pumpen). Im Shader als Exponent-Verhältnis auf der Luma wie HLGs OOTF: rgb · Y'^(γ/1,2 − 1), pro Bild gelesen, ohne
  die Kette neu zu bauen. Wirkt nur, solange der Bildverbesserungs-Pass läuft; der Sensor hört nur bei sichtbarem
  Player zu. Signalweg-Zeile „Raumlicht: 1 200 lx → Gamma 1,11 (Bezug 1,20)“.
- **HDR-Darstellung** (Einstellungen › Bild, „Automatisch“ ab Werk oder „Aus (Android rechnet um)“; `HdrToneMap`,
  `HdrToneMapEffect`, getestet in `HdrToneMapTest`): HDR10 und HLG auf einem Bildschirm, der diese HDR-Art nicht kann
  (`Display.HdrCapabilities.supportedHdrTypes`), rechnet Ordo selbst auf SDR um; ein HDR-Bildschirm bekommt HDR
  unverändert direkt vom Decoder. Nicht bei Dolby Vision, DRM und FFmpeg-Dekodierung (z. B. Tab A8: kein Hardware-
  Decoder für HEVC Main 10, dann rechnet Android wie bisher). Kurve: EETF aus ITU-R **BT.2408-9 Anhang 5** (bis
  BT.2390-8 dort): im PQ-Bereich 1:1 bis zu einem Knie, darüber ein Hermite-Spline, der genau auf
  der Spitze des Bildschirms endet; angewandt auf max(R,G,B), damit der Farbton bleibt; danach BT.2020 → BT.709
  (BT.2087-Matrix), Gamma 2,2. HLG bekommt die BT.2100-OOTF bei 1000 cd/m² (Systemgamma 1,2). Ziel = Spitzenhelligkeit
  des Bildschirms (`getDesiredMaxLuminance`, 100–2000 cd/m², sonst das HDR-Referenzweiß 203 cd/m² nach BT.2408 § 2.1).
  Die Quellspitze ist nicht die Mastering-Angabe, sondern gemessen (Idee aus libplacebos Peak-Erkennung in mpv, Code
  eigen): ein zweiter kleiner Pass vor dem eigentlichen auf 128 × 72 Blöcke (Maximum und mittleres Licht je Block aus
  2 × 2 von 4 × 4 Abtastpunkten, über vier Bilder versetzt, sodass alle 16 drankommen; über 1080p nur jedes zweite
  Bild), asynchron über PBO und Fence zurückgelesen (nichts wartet), 99,9-%-Wert eines Histogramms mit 1024 Stufen;
  geglättet über 20 Messungen, bei einem Sprung der mittleren Helligkeit über 3 % PQ gilt ein Szenenschnitt und die neue
  Szene zählt sofort (dazwischen gleitend ab 1 %, Schwellen wie libplacebo). Der Pass rechnet ohne `pow`: Kurve über dem
  Knie (256 Werte, bei neuer Spitze neu) und Ausgabestufe (1024 Werte) sind R16F-Tabellen, Fehler unter 0,2 % bzw. unter
  einem 10-bit-Code (Tests); größere Videos schreibt er gleich in Bildschirmgröße. Weg durch Media3: Ordos eigener Video-Renderer
  (`AudioRenderersFactory.buildVideoRenderers`, sonst wie Media3s) baut den Video-Graphen über `HdrGraph`; der lässt für
  diesen Fall die Ausgabe HDR (nur dann bekommen Effekte lineares BT.2020 in RGBA16F, sonst rechnet schon Media3s
  Eingangs-Shader mit fester Kurve um) und schreibt auf die Bildschirm-Fläche ohne BT.2020-PQ-Farbraum (wie Media3 auf
  einen Encoder schreibt). Die Fläche ist damit SDR, Android rechnet nicht ein zweites Mal um; der Effekt gibt dafür
  die Lichtwerte aus, deren PQ-Code dem gewünschten SDR-Code entspricht. Die Kette ist an den Renderer gebunden: ein
  Wechsel zwischen HDR-Pass und SDR in der Warteschlange baut den Bildschirm neu auf. Die Bildverbesserung (Lanczos,
  CAS, Deband) läuft bei HDR weiterhin nicht. Signalweg: „HDR10 → SDR von Ordo für diesen Bildschirm: Spitze gemessen
  … nits, Ziel … nits“. GPU-Zeit wird immer gemessen; liegt sie nach dem Einschwingen zwei Sekunden in Folge (je ≥ 10
  Bilder) im Mittel über 10 % der Bildzeit (Bildrate × Tempo: 24 fps 4,2 ms, 60 fps 1,7 ms; ohne Bildrate 2 ms),
  übernimmt Android bis zum Prozessende. Der neu aufgebaute Bildschirm zeigt dann einmal den Hinweis und im Signalweg
  „HDR10, Android rechnet auf SDR um: Ordos Umrechnung war hier zu langsam (… ms je Bild, Grenze … ms)“. Zwei Abweichungen vom Anhang nach dem
  Bild-Prüfpanel (21.11.2026, Lichter zu früh gesättigt): Knie tiefer, `KS = 2·maxLum − 1` statt `1,5·maxLum − 0,5`
  (`KNEE_OFFSET` 1 statt 0,5; bei Spitze 1083 auf 540 cd/m² liegt es bei 266 statt 380 cd/m², das Referenzweiß 203
  bleibt 1:1), und der Spline endet mit Steigung 0,75 statt 0 (`END_SLOPE`; 1 machte die Schulter in der zweiten
  Panel-Runde S-förmig). Gerechnet: Der Graukeil 400…1000 cd/m² liegt dann auf 211…249 (8 bit) statt auf 222…251 mit
  248–255 zusammengefallen, 900/950/1000 cd/m² liegen 3–4 Codewerte auseinander statt 0. Monoton und nie über dem Ziel
  für alle Ziele ≥ 100 cd/m² (Start-/Endsteigung 2 bzw. 1,5 × Sekante, innerhalb des Fritsch-Carlson-Kreises; Test).
  **Gemessen 21.11.2026, Tab S9 Ultra** (Adreno 740, Android 16; der Bildschirm kann HDR, darum im Entwickler-Build
  als SDR ausgegeben, Ziel 540 cd/m² aus `getDesiredMaxLuminance`), Testclips HDR10/HLG 1920 × 1080 und HDR10 3840 × 2160
  (Generator siehe PR): GPU-Zeit je Bild (`EXT_disjoint_timer_query`, Mittel je Sekunde) 1080p 0,74–1,07 ms (Spitze
  1,6 ms), 4K 1,9–2,7 ms. Mit der damals festen Grenze von 2 ms fiel 4K zurück (Log „HDR to SDR off: 2,18 ms“, Neuaufbau
  ohne Pass); mit der Bildzeit-Grenze bleibt 4K24 (4,2 ms) beim Pass, 4K60 (1,7 ms) fiele zurück. Der Pass ist speicherbegrenzt (RGBA16F lesen und schreiben;
  helle, schlecht komprimierbare Bilder kosten mehr). Gemessene Spitze: Nacht 191 (Soll 180), Tag 1 054 (Soll 1 000;
  Überschwinger der Kompression an Kanten), Szenenschnitt bei 4 s sofort erkannt, der stetige Anstieg 200→1000 ohne
  Schnitt (282 → 441 → 639 → 851 cd/m² je Sekunde). Bildschirmfoto Tag-Szene (8 bit): 203-cd/m²-Weiß 165 (Samsung 166),
  Streifen 900/950/1000 cd/m² 244/248/252 (Samsung 251/253/253), Graukeil 300…1000 cd/m² 196, 212, 220, 226, 231, 237,
  244, 252 (Samsung 188 … 251, 255); HLG gleich hell wie PQ (Samsungs eigene HLG-Wiedergabe: Weiß 138). Bild-Prüfpanel
  (codex, Gemini, Copilot, Cursor) Runde 2 (noch mit Steigung 1): alle vier „Ordo besser“, v. a. Lichter und HLG. Tab A8: kein HEVC-Main-10-Decoder, HDR läuft dort
  über FFmpeg ohne den Pass.
- **Bild anpassen** (⋮ › „Bild anpassen“, `PictureAdjustSheet`): Helligkeit, Kontrast, Sättigung, Farbtemperatur und
  Schärfe je −3…+3 mit −/+ (48 dp, kein Regler), live. Alles in **demselben** Pass von `PictureShader`: eine
  4×4-Farbmatrix (`PictureAdjust.colorMatrix`, getestet in `PictureAdjustTest`; Reihenfolge Farbtemperatur → Sättigung
  um die Rec.-709-Luma → Kontrast um 0,5 → Helligkeit; je Schritt ±0,03 / ×0,08 / ×0,15 / R·B ±3 %) nach dem
  Raumlicht-Gamma und vor Körnung und Dither; Schärfe + addiert 0,2 je Schritt zu CAS, Schärfe − mischt bis 60 % zum
  3×3-Mittel. Die Werte liest der GL-Faden je Bild (`PictureLive`), ohne die Kette neu zu bauen. Läuft die Kette
  nicht (z. B. Video so groß wie der Bildschirm), gelten die bestehenden Regeln (`PicturePolicy.pipeline(…, adjusted)`,
  `preEngage(…, adjusted)`): gemerkte Werte schalten die Kette schon vor `prepare()` ein, sonst einmal neu vorbereiten.
  Ohne Bildverbesserung dann ohne Lanczos und mit `ADJUST_ONLY` (nur Dither). Nicht bei HDR, DRM oder gescheiterter
  GPU (das Blatt sagt es). Gemerkt je Video (`PictureAdjustStore`, höchstens 300): nie für Tresor-Videos,
  `content://` anderer Apps oder bei „Keine Stellen merken“; „Weiterschauen löschen“ löscht sie mit. „Zurücksetzen“.
- **Zeilensprung entfernen** (Automatisch/An/Aus im selben Blatt): erkannt aus `Format.initializationData`
  (`Deinterlace`, getestet in `DeinterlaceTest`): H.264-SPS `frame_mbs_only_flag` 0, MPEG-2-Sequenz-Erweiterung
  `progressive_sequence` 0; bei H.264 mit Film-Bildrate (≤ 24,5 fps) gilt das Flag allein als unbekannt
  (Blu-ray-Encoder setzen es auch bei Vollbildern); andere Codecs gelten als unbekannt (Schalter). Ein eigener erster Pass auf den
  Original-Zeilen vor Lanczos (`DeinterlaceEffect`): Linear-Blend 1-2-1 nur dort, wo eine Zeile von beiden Nachbarn in
  dieselbe Richtung abweicht (Kammlinien), ruhige Flächen behalten ihre Auflösung. Kein YADIF (bräuchte die Nachbarbilder).
- **Lizenzen:** CAS MIT (Text im Kopf von `PictureShader.kt`), libplacebo LGPL-2.1-or-later (nach §3 als GPL-3.0
  weitergegeben); beide in `res/raw/licenses.xml`. Neue Abhängigkeit `media3-effect` 1.11.1.
- **Gerätetest:** `e2e/video-picture.sh` (`--write`-Liste in `e2e/run.sh`).

### Detail plus und Messwerte (`DetailPlus`, `DetailPlusEffect`, `MpvHook`, `PictureMeter`, `MeteredEffect`)

Quelle: `ordo-team/LOKALE-QUALITAETS-KI.md`, Empfehlungen 1 und 2. Logik ohne Android in `DetailPlus`, `MpvHook` und
`PictureMeter`, getestet in `DetailPlusTest`, `MpvHookTest`, `PictureMeterTest`.

- **Hochskalieren** (Einstellungen › Bild; die Wahl öffnet ein Klang-Sheet mit Symbol und kurzer Erklärung je Option): Standard (Lanczos) / Detail plus: Film / Detail plus: Zeichentrick /
  Automatisch (ab Werk seit 0.18). Film = **FSRCNNX x2 8-0-4-1** (igv, Shaderdatei LGPL-3.0-or-later, Repo GPL-3.0), Zeichentrick =
  **Anime4K CNN x2 M** (bloc97, MIT).
- **Automatisch** (`DetailPlus.auto`, getestet in `DetailPlusTest`) entscheidet je Film, in dieser Reihenfolge:
  Bildverbesserung aus (HDR, DRM, ausgeschaltet) → Lanczos; weniger als 1,5-fach → Lanczos; Netz auf dieser GPU nicht
  lauffähig, für diesen Film schon zurückgefallen oder **vorhergesagte** GPU-Zeit > 8 ms → nächste Stufe. Stufen: bei
  Anime (Pfad, Genre oder Titel: anime, zeichentrick, cartoon, manga, animation, OVA, Fansub-Gruppen, Muster
  `[Gruppe] Titel - 01`) Zeichentrick → Film → Lanczos, sonst Film → Lanczos (FSRCNNX schlug Lanczos+CAS auch auf
  Zeichentrick, Tabelle unten). Die Vorhersage ist die zuletzt gemessene GPU-Zeit je
  Megapixel Eingabe (`DetailPlus.Budget`, das Netz rechnet in Quellgröße) mal den Pixeln dieses Films, je Netz und
  App-Version in den Einstellungen gemerkt; ohne Messung zeigt Automatisch nie ein ungemessenes Netz: Lanczos spielt, während `DetailPlusBench` das Netz in einem eigenen GL-Kontext im Hintergrund misst: erst ein Bild 480×270 (ist es schon so langsam, dass ein 960×540-Film
  über das Dreifache von 8 ms bräuchte, endet die Messung dort: auf einem Budget-Gerät ~40 ms GPU statt elf volle
  Bilder), sonst 3 Aufwärm- und 8 Messbilder 960×540; je Bild GPU-Timer (0, GL-Fehler oder Disjoint → Wanduhr) und
  Takt direkt danach, Median auf den Höchsttakt umgerechnet. Scheitert die Messung, überspringt Automatisch dieses
  Netz für den Bildschirm (Anime: weiter mit Film). Tab S9 Ultra, frisch installiert (21.11.2026): 0,6 s Lanczos,
  Messung 4,3 ms/MP (auf dem Bildschirm 3,6 ms/MP, also zur sicheren Seite) → Film, 0 verworfene Bilder. Im
  Debug-Build simuliert `adb shell setprop debug.ordo.detailplus.slowdown 40` ein Budget-Gerät: ein Bild 480×270,
  178 ms/MP → Lanczos nach 0,4 s, das Netz erscheint nie auf dem Bildschirm. W90 und Tab A8 waren nicht per adb
  erreichbar: dort neu messen.
  Der Rückfall ist bei Automatisch still (kein Hinweis), der Signalweg nennt den Grund, z. B. „Automatisch: Detail plus
  Film, weil 960 × 540 → 2960 × 1665 und 5,6 ms frei“ oder „Automatisch: Lanczos 3, weil Detail plus hier 81,0 ms
  bräuchte (Ziel 8,0 ms)“.
- **Wann:** nur wenn die Bildverbesserung läuft (SDR, ohne DRM, eingeschaltet) und das Video mindestens **1,5-fach**
  vergrößert wird. Kette: Netz ×2 → `LanczosResample` auf die Oberfläche → Bildverbesserungs-Pass mit **halber**
  CAS-Stärke (das Netz schärft schon).
- **Einbau:** Die Original-mpv-Shader liegen unverändert in `assets/detailplus/` (Gewichte als Konstanten, kein
  Download, zusammen ~109 KB). `MpvHook` liest die `//!HOOK/BIND/SAVE/WIDTH/HEIGHT`-Pässe und erzeugt je Pass einen
  GLSL-ES-3.00-Fragment-Shader mit mpvs Makros (`NAME_pos/_pt/_size/_tex/_texOff`); weil libplacebo y = 0 oben hat und
  GL unten, spiegeln die Makros y. `DetailPlusProgram` (ein `GlEffect`) rechnet alle Pässe in eigenen **RGBA16F**-
  Texturen (Merkmale sind vorzeichenbehaftet, Media3s 8-bit-Pässe würden sie zerstören), Texturen werden nach der
  letzten Verwendung wiederverwendet. FSRCNNX arbeitet wie in mpv nur auf Luma (Y' aus R'G'B', BT.709); die Farbe kommt
  bilinear verdoppelt dazu.
- **Schneller (0.18):** `MpvHook.groups` zeichnet aufeinanderfolgende Pässe gleicher Größe, die nichts voneinander
  lesen, in einem Durchgang mit mehreren Render-Targets (FSRCNNX: 14 Pässe → 8 Durchgänge, die Paare lesen ihre
  Eingaben nur noch einmal; Anime4K bleibt bei 9). Luma liest FSRCNNX direkt aus dem Bild (kein eigener Luma-Pass, keine
  Luma-Textur). Der letzte Pass, die Verdopplung, schreibt direkt in Media3s Ausgabe samt Farbe (keine 2×-Half-Float-
  Textur, kein eigener Abschluss-Pass). Pässe in Quellgröße lesen ganze Texel (`texelFetch`, Rand wie
  `CLAMP_TO_EDGE`) und rechnen in **mediump** (Half-Float, auf Adreno doppelte Rate); der letzte Pass rechnet Positionen
  in highp, nur seine Summe in mediump. Braucht OpenGL ES 3 mit Half-Float-Rendertargets (ES 3.2 oder
  `EXT_color_buffer_(half_)float`); sonst kopiert der Pass nur und Ordo schaltet auf Lanczos zurück (Signalweg nennt den Grund).
- **Rückfall:** GPU-Zeit des Netzes im Mittel einer Sekunde **> 8 ms beim höchsten GPU-Takt, zwei Sekunden in Folge** (ab 10 gemessenen
  Bildern; gemessene Zeit × aktueller/höchster Takt aus `/sys/class/kgsl/kgsl-3d0/devfreq`, wo lesbar – Adreno; sonst
  die gemessene Zeit) → Lanczos für diesen Bildschirm, mit ruhigem Hinweis. Verworfene Bilder zählen nur, wo die GPU
  den Pass nicht messen kann (kein `EXT_disjoint_timer_query`): dann jedes im eingeschwungenen Abspielen (2 s nach
  Start, Sprung, Pause oder neuen Effekten), und ein Ruckel-Block von Media3 nimmt zuerst Detail plus, erst danach die
  ganze Bildverbesserung. Mit GPU-Timer sagen sie nichts über den Pass (Tab S9, 21.11.2026: 1–14 verworfene Bilder
  nach Start und Sprüngen schalteten ein 0,8-ms-Netz ab). Das ⋮-Umschalten setzt beides zurück.
- **Messwerte** (⋮ › Signalweg, unten, eingeklappt und aus): Antippen startet die Messung, erneutes Antippen beendet
  sie. Ohne Messung wird nichts umhüllt und nichts gemessen, außer der GPU-Zeit des Detail-plus- und des HDR-Passes (für den
  Rückfall). Gemessen werden: GPU-Zeit je Pass (Detail plus, Lanczos, Bildverbesserung, HDR → SDR) per `EXT_disjoint_timer_query`
  (`GL_TIME_ELAPSED_EXT`, Ergebnis Bilder später abgeholt, nichts wartet; ohne Erweiterung nur beim Messen per
  `glFinish` und CPU-Uhr), verworfene Bilder (`DecoderCounters`), thermische Reserve (`PowerManager.getThermalHeadroom`
  ab API 30, alle 5 s, Vorschau 10 s), Rechenzeit der Klang-Kette je Puffer und Ton-Unterläufe
  (`onAudioUnderrun`), Messdauer. „Als CSV teilen“ schickt eine Zeile je Sekunde (`ordo-messwerte.csv`; Spalten in
  `PictureMeter.HEADER`).
- **Qualität auf pop-os** (RTX 3070, ffmpeg 6.1.1 `libplacebo` mit denselben mpv-Dateien): Original → halbe Größe
  (bikubisch) → ×2 zurück, je 5 s (120–300 Bilder), PSNR/SSIM gegen das Original, alles über libplacebo mit
  `dithering=-1` und yuv420p (`utils/detailplus/quality.sh`, Rohwerte in `utils/detailplus/results-2026-11-20-pop-os.csv`). Lanczos+CAS: ffmpeg-`cas` 0,4 als Näherung an Ordos CAS.

  | Clip | Lanczos | Lanczos+CAS 0,4 | Anime4K CNN x2 M | FSRCNNX x2 8-0-4-1 |
  |---|---|---|---|---|
  | Realfilm (Tears of Steel 720p → 640×266) | 42,24 dB / 0,9905 | 42,22 / 0,9888 | 42,25 / 0,9899 | **43,82 / 0,9931** |
  | CGI (Sintel 1080p, 1920×816) | 43,89 / 0,9869 | 43,40 / 0,9833 | 44,31 / 0,9859 | **45,22 / 0,9887** |
  | Grafik/Text (Motion-Design 1080p) | 37,26 / 0,9819 | 37,35 / 0,9777 | 42,37 / 0,9876 | **42,28 / 0,9884** |
  | 2D-Zeichentrick (Sita Sings the Blues 1080p) | 37,57 / 0,9639 | 37,78 / 0,9656 | 39,63 / 0,9674 | **40,25 / 0,9738** |

  Werte: PSNR der Luma (dB) / SSIM der Luma. FSRCNNX schlägt Lanczos+CAS auf allen vier Clips (+1,6 bis +4,9 dB),
  Anime4K M nur auf Grafik und Zeichentrick deutlich; auf Realfilm ist es gleichauf und im SSIM knapp schlechter, darum
  „Automatisch“ = Film außer bei Anime-Namen. Echte Anime-Linienzeichnung (wofür Anime4K trainiert ist) war nicht im
  Testset; PSNR/SSIM bevorzugen glatte Ergebnisse, ein blinder A/B-Vergleich durch Belkis fehlt noch.
  **Port geprüft** (20.11.2026, pop-os, Desktop-GL über `#version 300 es`): Die von `MpvHook` erzeugten Pässe (alle 23
  kompilieren) laufen in einem Python-Nachbau von `DetailPlusProgram` (`utils/detailplus/dump.sh` und `harness.py`, gleiche Texturfolge,
  gleicher Abschluss-Shader). Anime4K-Ergebnis gegen libplacebos Lauf desselben Shaders auf demselben Bild: **66,4 dB**
  (Sita) und **61,4 dB** (Tears of Steel), also praktisch gleich; ohne die y-Spiegelung nur 47,7/45,8 dB. Damit stimmt
  die Ausrichtung. FSRCNNX (Luma-Weg mit bilinearer Farbe, RGB-PSNR eines Bildes): 40,61 dB gegen 40,50 ohne
  Spiegelung; bilinear allein 36,67 dB. Seit 0.18 prüft der Nachbau nur noch die Einzelpässe (ohne Gruppen, mit
  eigenem Abschluss-Shader); Gruppen und Abschluss in die Ausgabe prüft das Gerät (Bildtabelle unten).
- **Am Gerät gemessen (21.11.2026, Galaxy Tab S9 Ultra quer, 2960×1665, 24 fps, stumm, Ordo Dev 0.18.0 Beta-Build):**
  Werkzeuge in `utils/detailplus/device-*.sh` (Clips aus `device-clips.sh`: die 5-s-Clips von `quality.sh` auf 3 min
  geschleift). Je Pass per GPU-Timer in einem Messbuild (nicht im Repo), Takt per `devfreq/cur_freq` alle 5 s.

  | FSRCNNX, Eingabe 1267×540 | Pässe | GPU-Zeit bei 220 MHz | beim Höchsttakt 719 MHz (umgerechnet) |
  |---|---|---|---|
  | 0.17.0 | 16 | **13,45 ms** | 4,12 ms |
  | Gruppen + Luma aus dem Bild + Abschluss in die Ausgabe + texelFetch, highp | 8 | 11,38 ms | 3,48 ms |
  | … und mediump-Summen (0.18) | 8 | **8,11 ms** (−40 %) | 2,48 ms |

  Der Governor hält die GPU beim Abspielen bei 220–295 MHz (31–41 % des Höchsttakts). Die 8,10 ms aus der 0.17-QA
  waren darum die Zeit bei niedrigem Takt, nicht das, was das Netz braucht: Erst beim Höchsttakt ist die 8-ms-Grenze
  eine Grenze. Ein erster Anime-Lauf fiel nach 66 s an **einer** Sekunde mit 8,12 ms zurück (Takt gelesen, als die
  GPU gerade hochtaktete; sonst 1,4 ms): Seitdem zählt die GPU-Zeit erst, wenn zwei Sekunden in Folge zu langsam sind.
  Dauerläufe mit „Automatisch“ (echter Build, 3 min je Clip, Thermik-Status vorher/nachher 0):

  | Clip (Eingabe) | Wahl | GPU-Zeit Höchsttakt Mittel / Max | gemessen bei ~230 MHz | verworfene Bilder |
  |---|---|---|---|---|
  | 540p (1267×540) | Film | 2,49 / 3,44 ms | 8,13 ms | 0 |
  | 720p (1725×720) | Film | 4,60 / 6,52 ms | 13,89 ms | 0 |
  | 1080p (2588×1080) | Lanczos (1,1-fach) | – | – | – |
  | Anime 540p (960×540) | Zeichentrick | 1,42 / 1,65 ms | – | 0 |

  **Bild** (Standbilder 960×540 → 2960×1665 auf dem Tab, Bildschirmfoto gegen das Original, Lanczos-skaliert,
  `device-shots.sh`/`device-quality.sh`; SSIM-Y / PSNR-Y):

  | Bild | Lanczos 3 + CAS | Detail plus 0.17.0 | Detail plus 0.18 |
  |---|---|---|---|
  | Sintel (CGI) | 0,98884 / 45,35 dB | 0,98938 / 45,76 dB | 0,98936 / 45,64 dB |
  | Sita (Zeichentrick) | 0,93518 / 36,19 dB | 0,94376 / 37,34 dB | 0,94388 / 37,32 dB |

  0.18 rechnet so gut wie 0.17 (Unterschied im Rauschen des Ditherings) und bleibt über Lanczos+CAS. mediump kostet
  nichts messbar: highp-Summen 0,94147 / 36,78 dB gegen mediump 0,94144 / 36,77 dB (beide noch mit dem Farbfehler unten).
  Ein erster Stand verlor die Farbe (Sampler gesetzt, bevor das Programm aktiv war: alles grau, SSIM-Y fiel kaum);
  `device-quality.sh` misst darum auch die Farbspreizung. Offen: W90 und Tab A8 waren beim Lauf nicht per adb
  erreichbar; Pixel 9 nicht gemessen. Akku nicht gemessen.
- **Lizenzen:** Anime4K MIT, FSRCNNX LGPL-3.0-or-later (beide Hinweise stehen unverändert im Kopf der Shaderdateien und
  in `res/raw/licenses.xml`). Keine neue Laufzeitbibliothek.
- **Gerätetest:** `e2e/video-detailplus.sh` (`--write`-Liste).

## Hintergrund, Bild-in-Bild, Schlaf-Timer (Phase 3)

Code in `viewer/video/background/`; die Activity ruft nur `VideoBackgroundController` auf (Session bauen, `onStop`,
`onUserLeaveHint`, `onPictureInPictureModeChanged`, ⋮-Einträge, `release`). Der Player bleibt der Activity (kleinster
Umbau, kein Controller-Umweg); der Dienst beherbergt nur ihre Session.

- **Im Hintergrund weiterspielen** (Einstellungen › Wiedergabe, `VideoBackgroundPrefs.BACKGROUND`): Aus (Standard) /
  Nur Ton. Bei „Nur Ton“ startet `onStart` den eigenen `VideoPlaybackService` (`MediaSessionService`, FGS
  `mediaPlayback`) und hängt die Session des Players an; Ordo Musiks `AudioPlaybackService` und seine Warteschlange
  bleiben unberührt. Der Dienst startet, solange der Bildschirm vorn ist, weil Android 12+ das Wechseln in den
  Vordergrund aus dem Hintergrund verbietet; darum steht die Medien-Benachrichtigung bei „Nur Ton“ schon während
  des Schauens. `onStop` lässt ein laufendes Video dann weiterspielen und schaltet nur die Bildspur ab
  (`setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)`), `onStart` schaltet sie wieder ein, ohne Neustart. Schließen des
  Players oder seines Bild-in-Bild-Fensters pausiert immer (`VideoBackgroundRules.keepsPlaying`, getestet).
  Benachrichtigung: eigener Kanal `video_playback`, eigene ID 2001 (Media3s Standard 1001 ist die der Musik). Ihr
  Cover ist ein Bild des Videos (`VideoFrameLoader`: `MediaMetadataRetriever` an der aktuellen Stelle, mindestens
  10 % hinein; nur lokale Dateien und `content://`, übers Netz ohne Cover). Tippen auf Benachrichtigung oder
  Sperrbildschirm führt über `VideoSessionActivity` (zeigt nichts) zur Aufgabe des laufenden Players zurück.
  Der Dienst hat bewusst keinen `MediaSessionService`-Intent-Filter: Media3s `MediaButtonReceiver` erwartet genau
  einen solchen Dienst (den der Musik).
- **Bild-in-Bild** (Schalter, Standard an, `VideoBackgroundPrefs.PIP`; nur mit `FEATURE_PICTURE_IN_PICTURE`, sonst
  fehlt auch ⋮ › „Bild-in-Bild“): ab Android 12 `setAutoEnterEnabled` nur während der Wiedergabe, Android 8–11 über
  `onUserLeaveHint`. Seitenverhältnis des Videos (mit Pixelform, auf Androids 1:2,39–2,39:1 gekappt,
  `VideoBackgroundRules.pipAspect`), `sourceRectHint` aus der Bildfläche, `setSeamlessResizeEnabled(false)`. Aktionen
  −Sprung · Abspielen/Pause · +Sprung (Sprungweite aus den Einstellungen) über einen nicht exportierten Receiver.
  Im Fenster zeichnen Leiste, Hinweise und Pillen nichts (leere `clipBounds`, ihre Logik läuft unverändert weiter),
  Untertitel bleiben. Positionsspeicher läuft weiter (5-s-Takt). Fenster schließen pausiert.
- **Zurück im kleinen Fenster** (Schalter „Bei Zurück im kleinen Fenster weiterspielen“, Standard aus,
  `VideoBackgroundPrefs.BACK_PIP`, Issue #270): ein eigener `OnBackPressedCallback` im `VideoBackgroundController`
  (vor dem Frame-Modus von `VideoSeekPro` registriert, der also zuerst drankommt; Blätter und Dialoge haben eigene
  Fenster). Er ist nur eingeschaltet, solange Zurück wirklich in Bild-in-Bild ginge (`VideoBackgroundRules.backEntersPip`:
  Schalter an, `pipAvailability` frei, also Android 8+, `FEATURE_PICTURE_IN_PICTURE` und App-Op
  `OPSTR_PICTURE_IN_PICTURE` nicht ausgeschaltet; Video spielt gerade; kein Mehrfenstermodus, nicht schon im Fenster;
  keine Tresor-Videos). Neu berechnet wird bei Start, Wiedergabewechsel, Schalter, Fortsetzen und Fenstermodus-Wechsel.
  Ohne Schalter ist er nie eingeschaltet, Zurück läuft dann wie bisher über das System. Scheitert
  `enterPictureInPictureMode` trotzdem, schließt Zurück wie bisher. Ohne Bild-in-Bild steht der Schalter ausgegraut
  mit Grund in der Zusammenfassung. Home, „Nur Ton“ und Cast bleiben unverändert. Fenster schließen beendet den
  Player wie bei Home. Gerätetest: `e2e/video-back-window.sh`.
- **Schlaf-Timer** (⋮ › „Schlaf-Timer“, `VideoSleepTimer`): gleich breite Knöpfe Aus · 15 · 30 · 45 · 60 Min. · Ende des Videos;
  läuft er, nennt das Blatt die Restzeit. Die letzten 10 s blendet der Ton aus (`SleepTimerSchedule` der Musik), dann
  Pause. „Ende des Videos“ hält auch bei „Wiederholen“ oder „Automatisch weiter“ an.
- **Audiofokus, Kopfhörer:** wie bisher ExoPlayer (`handleAudioFocus`, `setHandleAudioBecomingNoisy`) – das entspricht
  den Standards der Musik (Ducken, Pause bei kurzem Verlust und weiter danach, Pause beim Abziehen), auch im
  Hintergrund. Die Musik-Schalter „Fokus: Pause statt leiser“ und „Weiter bei Kopfhörern“ gelten für Videos nicht.
- **Medientasten bei Musik und Video:** Android schickt sie an die zuletzt aktive Session (die zuletzt gespielt hat);
  wer zuletzt gestartet wurde, gewinnt. Weil Video den Audiofokus nimmt, pausiert die Musik beim Start eines Videos.
  Ist der Video-Player geschlossen, gehört die Session wieder allein der Musik.

### Öffentliche Schnittstelle (Haken für spätere Automatisierung, keine KI)

`viewer/video/background/VideoActions.kt` wie `MusicActions`: `VideoActions` (Datei/Ordner spielen, springen, Tempo,
Ton- und Untertitelsprache, Wiederholen setzen/weiterschalten, Schlaf-Timer, Zustand abfragen), `VideoSelection`
(ohne Android, getestet in `VideoSelectionTest`: Sprachkürzel normalisieren „deu“/„de-DE“ → „de“, passende Spur
wählen, Ordner-Warteschlange nach Namen), `ControllerVideoActions` auf einem verbundenen `MediaController`;
`VideoBackground.actions(context, controller)` liefert sie fertig (Token: `VideoBackground.session?.token`). Eigene
Session-Befehle (`VideoCommands`: `SLEEP_TIMER`, `SET_AUDIO_LANGUAGE`, `SET_SUBTITLE_LANGUAGE`, `SET_REPEAT`,
`CYCLE_REPEAT`, `GET_STATE`) bekommen nur Ordos eigene Controller (nicht die Benachrichtigung) und vertrauenswürdige
System-Controller (`isTrusted`); alle anderen dürfen wie bisher nur spielen und spulen, nie eigene Einträge setzen.

**Gerätetest:** `e2e/video-background.sh` (`--write`): Schlaf-Timer-Blatt, Home → `pinned` und spielt, Medientaste
im Bild-in-Bild, „Nur Ton“ mit Bildschirm aus (spielt, Position läuft, Kanal da), Aufwachen zeigt den Player. Danach
`e2e/audio-player.sh` (Musik-Warteschlange unberührt). Offen (messen): ob Samsung One UI Bild-in-Bild für Ordo
abschaltet; Medientasten bei zwei Sessions auf echten Geräten; ob `dumpsys` `mode=pinned` so schreibt.

## Untertitel (Phase 2)

Code in `viewer/video/subtitles/`, ohne neue Bibliothek. Knopf „Untertitel“ oben in der Leiste öffnet ein Blatt:
„Aus“, die Untertitel-Dateien, die Spuren im Film, „Untertitel laden…“ (Ordos eigene Auswahl, im Ordner des Films),
für eine Datei und eine Text-Spur im Film die Verzögerung, für eine Datei die Zeichenkodierung, für alle Filme den
**Untertitel-Stil** mit Live-Vorschau (16:9, links helles, rechts dunkles Bild, gezeichnet von Media3s eigener
`SubtitleView` wie im Player): Größe (60–200 % in 10-%-Schritten, −/+), Schrift (Standard, Kräftig, Schmal, Serifen;
Androids Schriftfamilien, keine mitgelieferte Schrift), Darstellung (Kontur, Schatten, Kasten), Farbe (Weiß, Gelb,
Cyan, Grün), Höhe (Abstand vom unteren Bildrand 2–30 %, −/+), „Wie System“ (Androids Untertitel-Einstellungen über
`CaptioningManager`, `setUserDefaultStyle`/`setUserDefaultTextSize`; Größe, Schrift, Darstellung und Farbe blenden
dann aus), „Stil der Datei“ (ASS/SSA behalten eigene Farben, Schriften, Größen) und „Stil zurücksetzen“. Keine Regler.

- **Dateien daneben** (`SubtitleFiles.sidecars`, getestet in `SubtitleFilesTest`): gleicher Name wie der Film, ohne
  Groß-/Kleinschreibung, Endung `.srt .vtt .ass .ssa .ttml .dfxp`, dazwischen Kürzel wie `film.de.srt`,
  `film.en.forced.srt`, `Film.DEU.ass`, `film.German.srt`, `film.mkv.srt`. Die erste Sprachangabe zählt (ISO 639-1/-2
  samt `ger`/`fre` …, englische Namen); `cc`, `sdh` gelten als Hörgeschädigten-Kennung; `hi` ist als erste Sprachangabe Hindi (`film.hi.srt`), nach einer Sprache
  (`film.en.hi.srt`) zählt nur die erste. Die Codepage wählt die Hauptsprache (`ru-RU` → 1251). Nur für
  Ordos Pfade (auch SMB/SFTP), nie für `content://` anderer Apps; dort geht nur „Untertitel laden…“.
- **Zeichensatz** (`TextCharset`, gemeinsam mit Ordo Musik): BOM (UTF-8, UTF-16), dann streng UTF-8 (`REPORT`),
  sonst eine alte Windows-Codepage: nach dem Sprachkürzel der Datei (1250 Mitteleuropa, 1251 Kyrillisch, 1253
  Griechisch, 1254 Türkisch, sonst 1252), ohne Kürzel erkennt Ordo kyrillischen/griechischen Text an den Bytes (über
  80 % der Buchstaben ab 0xC0), sonst zählt die Gerätesprache. Android hat keinen öffentlichen Zeichensatz-Erkenner
  (`android.icu.text.CharsetDetector` ist verborgen). Im Blatt zeigt „Automatisch (windows-1252)“, was erkannt wurde;
  UTF-8, ISO-8859-15 und die Codepages lassen sich je Datei erzwingen (`SubtitleStore.Entry.charsetFile`, der
  Inhalts-Schlüssel der Datei: Größe + CRC32). Gültiges UTF-8 mit Umlauten und Dateien mit BOM liest Ordo immer als
  Unicode: eine erzwungene Codepage hätte nur „fÃ¼r“ ergeben (Tab S9 des Besitzers, 20.11.2026, nach einem
  Crawler-Lauf); die Wahl wird dann vergessen. Eine Wahl älterer Versionen (galt für alle Dateien des Films) wird verworfen.
  Dieselbe Erkennung gilt für Liedtexte (`.lrc`/`.txt`), M3U-Wiedergabelisten und die Untertitel beim Streamen.
- **Darstellung:** Die Datei wird selbst gelesen und mit Media3s eigenen Parsern (`DefaultSubtitleParserFactory`:
  SubRip, SSA/ASS, WebVTT, TTML) zerlegt, dann alle 50 ms nach der Abspielstelle in die `SubtitleView` des
  `PlayerView` gelegt (`SubtitleTimeline`); die Textspuren des Players sind dabei aus. ASS: nur Text und Lage
  (`\an`, `\pos`), keine Effekte. Höchstens 8 MB je Datei.
- **Verzögerung** ±0,1 s / ±1 s (höchstens ±10 min) verschiebt nur die Suche in der Zeitleiste, ohne Neuladen.
- **Text-Spuren im Film** (SRT, ASS, WebVTT, TX3G, CEA in MKV/MP4) zeichnet Ordo selbst: `Player.Listener.onCues`
  legt jede Cue-Gruppe mit ihrer Zeit in eine `EmbeddedCueQueue` (getestet in `EmbeddedCueQueueTest`: Verzögerung,
  Pause, Tempo, Sprung, Lese-Hilfe); gezeigt wird alle 50 ms die Gruppe für Abspielstelle − Verzögerung. Pause und Tempo
  brauchen nichts Eigenes, ein Sprung leert die Warteschlange, der Renderer schickt die neue Stelle. Für „früher“
  (negative Verzögerung) fragt `SubtitleLead` (ein `ForwardingRenderer` um Media3s `TextRenderer`) den Renderer um die
  Verzögerung voraus; die Cues warten dann in der Schlange. Ändert sich dieser Vorlauf, springt Ordo an dieselbe Stelle
  (kurzes Nachladen wie bei der Ton-Verzögerung), sonst fehlten die übersprungenen Zeilen. Geänderte
  Hörgeschädigten-Einstellungen gelten für Zeilen ab dann. Grenze: weiter voraus als Media3 gepuffert hat (rund 50 s)
  kommt eine frühe Zeile zu spät. Nach einem Sprung fehlen bei positiver Verzögerung bis zu deren Länge die Zeilen
  vor der Sprungstelle. Hörgeschädigten-Optionen (Geräusche, Sprecherfarben) und die Lese-Hilfe (Zeile bleibt ihre
  Lesezeit, nie über die nächste) gelten wie bei Dateien; „Langsamer bei schnellem Text“ nur für Dateien (die Dauer
  einer Spur-Zeile ist erst an ihrem Ende bekannt). **Bild-Untertitel** (PGS, VobSub, DVB) bleiben bei Media3s eigener
  Darstellung ohne Verschiebung; das Blatt sagt „Verschieben nur für Text-Untertitel“.
- **Spuren im Film** (MKV/MP4: SRT, ASS, WebVTT, TX3G, PGS, VobSub, DVB) gehen über `TrackSelectionOverride`. Ohne Wahl
  kommen nur „erzwungene“ Spuren von selbst (`setIgnoredTextSelectionFlags(SELECTION_FLAG_DEFAULT)`). Bild-Untertitel
  (PGS, VobSub, DVB) nimmt der Stil nicht an; das Blatt sagt das.
- **Automatisch** (`SubtitleChoice.pick`, getestet in `SubtitleLogicTest`): zuerst die für diesen Film gemerkte Wahl
  (Spur nach ID, sonst nach Sprache); sonst bei „Untertitel automatisch an“ (Standard an), wenn der Ton nicht schon in
  der bevorzugten Sprache ist: Datei in der Sprache, Spur in der Sprache, Datei ohne Sprachkürzel.
- **Gemerkt je Film** (`SubtitleStore`, SharedPreferences `video_subtitles`, Schlüssel = Pfad-URI): Wahl, Verzögerung,
  Zeichensatz (nur für die Datei, für die er gewählt wurde); höchstens 300, älteste fliegen; nicht bei „Keine Stellen merken“, gelöscht mit „Weiterschauen löschen“.
  Der Stil gilt für alle Filme.
- **Lage und Größe im Bild:** `SubtitleView`, Content-Frame und Oberfläche füllen den ganzen Player; das Bild setzt
  Ordos Bild-Pipeline mit Balken ein, und `player.videoSize` ist die Ausgabe der Effekt-Kette (so groß wie die
  Oberfläche). Die sichtbare Bildhöhe kommt deshalb aus `player.videoFormat` (Breite, Höhe, Drehung,
  Pixel-Seitenverhältnis) und der Einpassung (nur „Einpassen“ hat Balken; `VideoSubtitles.pictureHeight`). Größe und
  Abstand rechnet Ordo auf sie um (BBC: Anteil der „active video height“); vorher standen die Zeilen hochkant riesig im schwarzen Balken
  unter dem Bild (Tab A8, 20.11.2026). Abstand vom unteren Bildrand nach Wahl (Standard 8 % wie Media3). Ist die
  Bedienleiste sichtbar, rücken die Untertitel 3 % über sie, gemessen auf dem Bildschirm (`getLocationOnScreen` von
  `SubtitleView` und Leiste), neu bei jedem Layout von beiden und jeder neuen Videogröße. Vorher fehlte das beim
  ersten Anhalten (Tab A8, 20.11.2026: die Zeile lag auf der Zeitleiste). WebVTT-Zeilen mit Standardlage (negative
  Zeilennummer) und ASS-Zeilen unten (`\an1`–`\an3`, Bruchteil ≥ 0,8) setzt Media3 an den Rand der View, an der
  Polsterung vorbei: Ordo macht sie zu Zeilen ohne Lage (`VideoSubtitles.isAtBottom`), damit Abstand und Leiste
  gelten. Lagen oben und in der Mitte (Schilder, `\pos`) bleiben.
- **Videoinfos** nennen die Dateien als weitere Untertitel-Zeilen („Deutsch · film.de.srt“).
- **Schnittstelle für später:** `VideoSubtitles.choices()`, `currentChoice()`, `choose()`, `pickFile()`; keine KI im
  Player.

### Lese-Hilfe, Hörgeschädigte, Kontrast (aus `ordo-team/WISSENSCHAFT.md` §3)

Gilt für Untertitel-Dateien (deren Zeiten Ordo selbst führt); Spuren im Film zeigt Media3 mit ihren eigenen Zeiten.

- **Lese-Hilfe** (`ReadingAid`, Einstellung Aus / Normal 17 / Langsam 13 / Schnell 20 Zeichen pro Sekunde, Standard 17):
  Jede Zeile braucht das Längste aus Zeichen ÷ Grenze, **0,3 s pro Wort** und **1 s pro Zeile**. Zeigt die Datei sie
  kürzer, bleibt sie länger stehen, aber höchstens bis zum Beginn der nächsten Zeile (nie überlappend; Überlappungen,
  die die Datei selbst hat, bleiben). Zeichen zählen mit Leerzeichen, ein Zeilenumbruch als eines. Stücke einer Zeile
  (WebVTT/TTML liefern Abschnitte) werden vorher zusammengelegt. Die Zeiten des Films ändern sich nie, Bild und Ton
  bleiben synchron.
- **Bei schnellem Text kurz langsamer** (Standard aus): Solange eine Zeile über der Grenze steht, läuft der Film mit
  0,9× seines Tempos (Tonhöhe bleibt), danach wieder wie vorher. Hat der Nutzer das Tempo inzwischen selbst geändert,
  bleibt seins.
- **Geräuschbeschreibungen zeigen** (Standard an): aus, so verschwinden `[…]` und `(GROSSBUCHSTABEN)` samt leer
  gewordener Zeilen; `(klein geschrieben)` ist Dialog und bleibt (`Sdh`).
- **Sprechernamen farbig** (Standard an): `ANNA:` am Zeilenanfang bekommt je Sprecher eine Farbe in der Reihenfolge der
  BBC (Gelb, Cyan, Grün; Weiß ist der Text), über den ganzen Film gleich.
- **Kontrast:** Standard ist „Kasten“ (Weiß auf Schwarz, BBC-Richtlinien 8.1). Sein Alpha ist mindestens 0,75 und so
  hoch, dass jede Farbe auch über reinem Weiß **≥ 4,5:1** erreicht (WCAG 2.2, 1.4.3; geprüft in `ReadingAidTest`
  über zehn Hintergründe für Weiß, Gelb, Cyan, Grün). „Ohne“ gibt es nicht mehr (Text ohne Rand verschwand auf hellen
  Bildern); eine alte Wahl „Ohne“ wird zu „Kontur“, alte Größen S/M/L/XL zu 80/100/130/160 %.
- **Standard-Größe** (`SubtitleStyle.baseFraction`): auf Handys (kleinste Breite < 600 dp) 6,4 % der Bildhöhe, also
  eine Zeile von etwa 7,5 % (BBC 9.2.1: 7–8 % bei 16:9; 9.2.2: auf kleinen Handys die volle Größe); auf Tablets
  Media3s 5,33 % (BBC 9.2.2: 0,6–0,8 der Autorengröße). Standard-Schrift „Kräftig“ (`sans-serif-medium`), wie mpv
  (`--sub-font=sans-serif`) eine serifenlose. Höchstens zwei Zeilen sind Sache der Datei (BBC 3.3, Netflix TTSG); Ordo
  bricht nicht selbst um.
- Von den Dateien bleiben nur Kursiv, Fett und Unterstrichen; Farben und Größen der Datei weichen der Wahl im Blatt,
  außer bei „Stil der Datei“.

Quellen (geprüft laut `WISSENSCHAFT.md` §7): Netflix *English (USA) Timed Text Style Guide* (≤ 20 Z/s Erwachsene,
≤ 17 Kinder) und *Swedish Timed Text Style Guide* (≤ 17 / ≤ 13); *BBC Subtitle Guidelines*
(bbc.co.uk/accessibility/forproducts/guides/subtitles: 0,3 s pro Wort, Weiß auf Schwarz, Sprecherfarben); Szarkowska,
Gerber-Morón 2018, PLOS ONE, doi:10.1371/journal.pone.0199331 (20 Z/s für die meisten lesbar, zu langsame Untertitel
stören); Jensema 1998, American Annals of the Deaf, doi:10.1353/aad.2012.0073 (≈ 145 Wörter/min angenehm, Probleme ab
170); Burnham et al. 2008, J. Deaf Stud. Deaf Educ., doi:10.1093/deafed/enn003 (Lesekompetenz wichtigster Faktor,
darum Stufen nach Wunsch statt nach Alter); W3C *WCAG 2.2* 1.4.3. Annahme, nicht belegt: dass das Verlängern selbst
das Verstehen verbessert (Nutzertest offen).

## FFmpeg-Ton

Günstige Geräte (Unisoc W90) haben keine Decoder für AC3, E-AC3, DTS und TrueHD; MKV-Filme liefen dort stumm. Ordo
bringt dafür Media3s FFmpeg-Erweiterung (`decoder_ffmpeg`, nicht auf Maven) mit, nur für Ton und nur mit diesen
Decodern.

- **Wahl des Decoders:** `DefaultRenderersFactory` mit `EXTENSION_RENDERER_MODE_ON` im Video-Player, in der
  Spurprüfung der Videoinfos (`VideoInfo.probeTracks`, damit „unterstützt“ stimmt) und im Musik-Player
  (`AudioRenderersFactory`, die Klang-Kette wirkt auch auf FFmpeg-Ton). Der Plattform-Decoder kommt zuerst, FFmpeg nur,
  wenn das Gerät die Spur nicht kann (Media3-README, „Using the module with ExoPlayer“). `FfmpegRendererTest` prüft
  den Konstruktor, den Media3 per Reflexion sucht.
- **Bau:** `utils/ffmpeg-audio/build.sh` folgt `libraries/decoder_ffmpeg/README.md` von Media3 1.11.1: Media3-Tag
  `1.11.1`, FFmpeg-Tag `n6.0.1` (Zweig release/6.0, wie das README empfiehlt), Media3s `build_ffmpeg.sh` mit
  `ANDROID_ABI=24` (minSdk) und den Decodern `ac3 eac3 dca truehd mlp`, NDK 30.0.16248370, danach `ffmpeg_jni.cc`
  über Media3s `CMakeLists.txt` und gestrippt. ABIs: arm64-v8a, armeabi-v7a, x86_64 (wie die übrigen nativen Teile;
  x86 nicht). Die Configure-Zeile ist die von `build_ffmpeg.sh`: `--target-os=android --enable-static
  --disable-shared --disable-doc --disable-programs --disable-everything --disable-avdevice --disable-avformat
  --disable-swscale --disable-postproc --disable-avfilter --disable-symver --enable-swresample --extra-ldexeflags=-pie
  --disable-v4l2-m2m --disable-vulkan --enable-decoder=…` je Decoder.
- **Nicht in git:** Die `.so` (je ABI gut 1 MB, zusammen über 3 MB) baut Gradle selbst: `:ffmpeg:buildFfmpegAudio`
  läuft vor `preBuild`, einmal je Checkout (rund eine Minute, braucht Netz, git, make, cmake und das NDK) und legt sie
  in `ffmpeg/build/ffmpeg-audio/<abi>/`. Neu nur, wenn sich das Skript ändert oder `clean` lief. In git liegen
  Media3s Java-Quellen und `proguard-rules.txt` (aus `libraries/decoder_ffmpeg` des Tags, unverändert bis auf
  `ExperimentalFfmpegVideoRenderer` und eine Regel, siehe „Software-Video“); bei einem
  Media3-Update von Hand neu kopieren, das Skript fasst sie nicht an.
- **Lieferkette:** Das Skript führt fremde Skripte aus (`build_ffmpeg.sh`, FFmpegs `configure`). Darum sind beide
  Quellen auf Commits festgenagelt (`MEDIA3_SHA` 8c6678b6… für Tag 1.11.1, `FFMPEG_SHA` c41ff724… für n6.0.1); nach
  dem Klonen bricht es ab, wenn `git rev-parse HEAD` abweicht (ein umgehängter Tag fällt so auf). In der CI läuft der
  Bau in einem eigenen Schritt „Build FFmpeg decoders“ (NDK installieren, `:ffmpeg:buildFfmpegAudio`, `.so`
  prüfen), in `play-internal.yml` vor dem Schritt, der den Signierschlüssel schreibt; spätere Gradle-Aufrufe
  überspringen ihn mit `-x :ffmpeg:buildFfmpegAudio`.
- **16 KB:** `build.sh` linkt mit `-z max-page-size=16384` und bricht ab, wenn ein `.so` kleiner ausgerichtet ist.
  Es nimmt immer das festgelegte NDK 30, nicht `$ANDROID_NDK_HOME` (GitHub-Runner zeigen dort auf ein älteres NDK;
  so kam in der CI einmal 0x1000 heraus). `utils/check-16k.sh` auf Beta-APK und -AAB grün (LOAD align 0x4000).
- **Größe** (Beta, 19.11.2026, `bundletool get-size total --dimensions=ABI`, Download MIN): arm64-v8a
  10 078 893 → 10 633 839 B (+554 946), armeabi-v7a 7 563 956 → 8 111 850 B (+547 894), x86_64 10 295 238 →
  10 857 989 B (+562 751), x86 +12 420 (nur Java). Universal-APK 19 081 336 → 20 726 236 B (+1 644 900), AAB
  29 617 397 → 31 277 543 B (+1 660 146). `libffmpegJNI.so` entpackt: arm64 1 160 616, armv7 1 060 880, x86_64
  1 209 128 B.
- **Lizenz:** FFmpeg ohne `--enable-gpl`, `--enable-nonfree` und `--enable-version3`, also LGPL-2.1-or-later;
  statisch gelinkt, was bei Ordos offenem GPL-3.0-Quelltext erlaubt ist (LGPL-2.1 § 3/§ 6). Über › Lizenzen nennt
  „This software uses libraries from the FFmpeg project under the LGPLv2.1“ mit Link auf den Quell-Tarball
  `ffmpeg-6.0.1.tar.xz` (Checkliste https://ffmpeg.org/legal.html). Media3s Wrapper ist Apache-2.0 (schon gelistet).
  Patente ungeprüft (FFmpeg selbst: „We do not know“).
- **Updates:** Bei einem Media3-Update `MEDIA3_TAG` im Skript mitziehen; `FfmpegRendererTest` schlägt an, wenn der
  Konstruktor nicht mehr passt.

## Dialog freistellen plus (`DialogIsolation`, `DialogModel`)

Ein Sprachmodell (DeepFilterNet3, MIT oder Apache-2.0) schätzt die Sprache `S` in der Mitte `M = (L+R)/2`; der Rest
der Mitte wird um 9 dB gesenkt, die Seite bleibt: `M' = S + g·(M − S)`. Läuft als eigener `AudioProcessor` hinter dem
Downmix (5.1/7.1 also nach Ordos Stereo-Mix) und vor der Klang-Kette, nur bei 16-bit-Stereo mit 48 kHz.
- **Lippensynchron:** Das Modell antwortet 1440 Samples (30 ms) später; Mitte und Seite warten gleich lange und die
  ersten 1440 Ausgabe-Frames nach jedem Flush fallen weg. Ausgabe-Frame i = Eingabe-Frame i, kein A/V-Versatz.
  Am Ende des Films kommt der zurückgehaltene Rest heraus (`getOutput`/`isEnded`). Ein/Aus gleitet über 0,2 s.
- **Modell nur nach Einschalten und Bestätigen:** Ab Werk aus. Beim ersten Einschalten fragt ein Dialog; nur „Laden“
  holt es (8 MB) von GitHub, fest auf Commit `7b14b895`, und behält es nur mit passender SHA-256 (`filesDir/models`,
  vor jedem Laden erneut geprüft). „Abbrechen“ lässt die Option aus, ohne Verbindung.
- **Zusammen mit dem Dialog-Verstärker:** zwei eigene Schalter. Beide an: erst freistellen, danach misst und steuert
  der Dialog-Verstärker wie bisher auf seinen LU-Abstand.
- **Zu langsam = weg:** Nach dem Laden misst Ordo 300 Hops (3 s) auf dem Gerät. RTF > 0,7 → Option verschwindet.
  Schlägt ein Hop fehl, misst Ordo einmal neu; scheitert auch das, bleibt die Option für diesen Film aus und es wird
  nichts gespeichert (beim nächsten Film misst Ordo wieder).
  Die Bibliothek `libordo_df.so` gibt es nur für arm64-v8a und x86_64 (`utils/deepfilter/build.sh`, wie FFmpeg aus
  festen Quellen gebaut), anderswo erscheint die Option nicht.
- Messung und Hörtest: `~/ordo-team/DF3-MESSUNG.md` (Tab S9 RTF 0,057, S21 0,10, A8 0,34–0,55).

## Software-Video

Günstige Chips können manche Formate nicht oder melden sie und scheitern dann (W90, Unisoc, Android 16: HEVC 10-Bit,
19.11.2026); Xvid/DivX (MPEG-4 ASP), MPEG-2 und VC-1 sind laut Android-Liste nicht zugesagt. Dafür dekodiert Ordo
diese Formate selbst mit FFmpeg, aber nur, wenn kein Decoder des Geräts sie nimmt.

- **Wahl des Decoders:** Media3s `ExperimentalFfmpegVideoRenderer` ist in 1.11.1 nur ein Platzhalter (sagt immer
  „nicht unterstützt“, PR 1591 seit 2024 offen). Ordo ersetzt die Klasse im Modul `:ffmpeg` durch eine echte; der
  Name und der Konstruktor bleiben, also lädt `DefaultRenderersFactory` sie mit `EXTENSION_RENDERER_MODE_ON` von
  selbst: hinter dem Video-Renderer des Geräts, im Player, in `VideoInfo.probeTracks` und im Musik-Player. Media3 nimmt
  den Renderer mit der besten Einstufung; FFmpeg gewinnt also nur, wenn das Gerät „nicht unterstützt“ oder „übersteigt
  die Fähigkeiten“ meldet.
- **Gerät meldet das Format und scheitert:** `VideoDecoderFallback` (ein `MediaCodecSelector`) blendet nach einem
  Fehler des Geräte-Decoders (`DecoderInitializationException`, `MediaCodecDecoderException`, `CodecException` beim
  Video-Renderer) dessen MIME-Typ für diesen Player aus und ruft `prepare()` noch einmal, an derselben Stelle. Kann
  FFmpeg den Typ nicht oder scheitert auch FFmpeg, bleibt es bei der ruhigen Fehlermeldung (kein zweiter Versuch).
  Getestet in `VideoDecoderFallbackTest`.
- **Herkunft des Renderers:** Der Video-Teil stammt aus nextlib (anilbeesetti/nextlib, GPL-3.0, Tag
  `v1.11.1-0.18.0`, Commit `d774e7e6…`): `ffvideo.cc` (JNI-Namen auf `androidx.media3.decoder.ffmpeg` umgestellt, die
  Hilfsfunktionen aus Media3s `ffmpeg_jni.cc`), `FfmpegVideoDecoder` (eigene MIME-Tabelle, Extradaten für jedes Format
  mit Init-Daten, Java-11-Syntax), `DrainingDecoder` (nur das Paket). Er dekodiert mit allen Kernen
  (`availableProcessors`), rechnet jedes Bild mit libswscale nach RGBA um und schreibt es selbst in die Surface
  (`ANativeWindow_lock`); 10-Bit wird dabei auf 8 Bit gebracht, HDR nicht auf den Bildschirm durchgereicht.
- **Formate:** `h264 hevc mpeg2video mpeg4 h263 msmpeg4v2 msmpeg4v3 vc1`. Damit: HEVC 8/10 Bit, H.264 (High 10,
  4:2:2), MPEG-2 (TS, PS, MKV), Xvid/DivX in AVI und MKV, DivX 3 (MP43) und MP42 in AVI, H.263, VC-1 in MKV (`WVC1`).
  Nicht dabei: AV1 (FFmpeg braucht dafür dav1d, Pflicht im Gerät ab Android 14), VP8/VP9 (seit Android 4.4 im Gerät).
- **ASF/WMV: nicht unterstützt.** Media3 hat keinen ASF-Extractor (nicht in `DefaultExtractorsFactory`), einer wäre
  kein kleiner Eigenbau. `.wmv`/`.asf` zeigen die Formatmeldung mit „Mit anderer App öffnen“. WMV3 kommt in keinem
  anderen Container an, darum fehlt auch der Decoder.
- **Signalweg und Bildverbesserung:** Der Decoder heißt `ffmpegLavc…-hevc`; der Signalweg zeigt „Software-Dekodierung
  (FFmpeg), weil der Chip dieses Format nicht kann“. Die Bildverbesserung (OpenGL-Kette) bleibt aus
  (`PicturePolicy.Off.SOFTWARE`): FFmpeg schreibt selbst in die Surface, und die CPU braucht ihre Leistung. Läuft die
  Kette schon, baut der Player den Bildschirm neu auf (wie bei HDR/DRM); das Video ist für diesen Prozess gemerkt,
  damit es nicht wieder mit Kette startet. Verwirft das Gerät mehr als 2 Bilder je Sekunde, erscheint einmal je Prozess
  ruhig „Dieses Video läuft über Software-Dekodierung und kann auf diesem Gerät ruckeln.“
- **Bau:** derselbe Lauf wie beim FFmpeg-Ton (`utils/ffmpeg-audio/build.sh`, dieselben festgenagelten Commits). Einzige
  Änderung an Media3s `build_ffmpeg.sh`: die Zeile `--disable-swscale` fällt weg (das Skript prüft vorher, dass es sie
  gibt). Media3s `ffmpeg_jni.cc` und `ffvideo.cc` baut `ffmpeg/src/main/jni/CMakeLists.txt` zu einer
  `libffmpegJNI.so`. `proguard-rules.txt` bekam eine Zeile: `VideoDecoderOutputBuffer` bleibt ungekürzt, weil
  `ffvideo.cc` Felder und Methoden per Namen anspricht.
- **Abgewogen: nextlib als fertiges AAR** (`nextlib-media3ext:1.11.1-0.18.0`, Maven Central, gemessen 20.11.2026):
  `.so` gepackt arm64 4 722 836 B, armv7 4 505 327 B, x86_64 5 621 365 B je ABI, also über dem Rahmen von +3 MB; die
  Decoder-Liste ist fest (kein `mpeg4`, kein `vc1`, dazu libass, dav1d, alle Ton-Decoder) und ließe sich nur mit einem
  eigenen Bau von nextlibs `setup.sh` kürzen. Der eigene Bau braucht dagegen nur den Video-Renderer (rund 1 300 Zeilen).
- **Größe** (Beta, 20.11.2026, `bundletool get-size total --dimensions=ABI`, Download MIN, gegen
  `integrate/0.16.0`): arm64-v8a 10 809 230 → 12 210 765 B (+1 401 535), armeabi-v7a 8 286 365 → 9 551 988 B
  (+1 265 623), x86_64 11 031 793 → 12 454 112 B (+1 422 319), x86 +12 907 (nur Java). AAB 31 695 581 →
  35 777 332 B. `libffmpegJNI.so` entpackt (Ton und Video): arm64 4 469 800, armv7 4 007 688, x86_64 5 244 904 B.
  16 KB: `utils/check-16k.sh` auf Beta-APK und -AAB grün (LOAD align 0x4000).
- **Lizenz:** FFmpeg bleibt LGPL-2.1-or-later (weiter kein `--enable-gpl`, `--enable-nonfree`, `--enable-version3`;
  libswscale ist LGPL). Der nextlib-Code ist GPL-3.0 wie Ordo; Über › Lizenzen nennt ihn.

## Offen (messen)

Ruckler beim Drehen auf dem Tab; AC3/E-AC3/DTS in MKV auf Tab S9 Ultra und S21; Puffer und Spulen großer Filme über
SMB/SFTP; Vergleich mit Samsung Video und Google Fotos; ob `sensorLandscape` auf dem Tab unter Android 16 wirkt;
AC3/DTS über FFmpeg auf dem W90 (Ton, CPU-Last); wie `dumpsys media_session` die Session `video.<UUID>` benennt;
Software-Video auf dem W90: springt FFmpeg bei HEVC 10-Bit ein (Signalweg), CPU-Last und verworfene Bilder bei
720p/1080p HEVC 10-Bit, MPEG-2 576i, Xvid; Akku je Stunde; ob der Wechsel Gerät → FFmpeg auf derselben Surface sauber
klappt und zurück beim nächsten Video.

## Profi-Spulen (`viewer/video/seek`)

Alles in `VideoSeekPro` (Bedienung), `SeekThumbnails`, `SeekBarMarks`, `SeekKeys` und `SeekLogic` (ohne Android,
getestet in `SeekLogicTest`). Der Player-Bildschirm reicht nur Berührungen, Tasten und die Wisch-Vorschau durch;
die neuen Einträge hängt `VideoSeekPro` selbst ins ⋮-Menü und in die Ansicht.

- **Vorschaubild:** Beim Ziehen am Balken (nach dem 150-ms-Halten) und beim waagrechten Spul-Wisch steht über dem
  Balken ein Bild der Zielstelle mit dem Kapitelnamen. `MediaMetadataRetriever` auf einem Hintergrund-Thread, nächstes
  Schlüsselbild (`OPTION_CLOSEST_SYNC`, schnell, bis zu einem Schlüsselbild-Abstand daneben), 160 dp breit (Tablet
  220 dp), LRU im Speicher (12 MB). Raster: Länge / 200, mindestens 1 s, höchstens 10 s. Nur lokale Dateien und
  `content://`; SMB/SFTP/WebDAV/FTP zeigen kein Bild (ein zweiter Leser über das Netz würde mit der Wiedergabe
  konkurrieren), nur den Kapitelnamen, wenn es einen gibt.
- **Kapitel:** Media3 1.11 liest Kapitel aus MP4 (Nero/QuickTime) und Matroska als `Chapter` in den Metadaten der
  Spuren. Ab zwei Kapiteln: Striche im Balken, ⋮ › „Kapitel“ als Blatt (aktuelles mit Abspiel-Symbol in der Akzentfarbe, „Läuft gerade“ für TalkBack,
  Tippen springt), Name in der Vorschau.
- **Einzelbild:** ⋮ › „Einzelbild“ pausiert und zeigt unter der Titelleiste ‹ Bild n › ✕; Tasten `,` und `.` gehen
  auch ohne die Leiste. Ziel = Anfang des nächsten/vorigen Bildes aus der Bildrate der Videospur (sonst 30 fps),
  abgerundet auf ms; ExoPlayer sucht standardmäßig exakt (`SeekParameters.DEFAULT` = `EXACT`), dekodiert ab dem
  Schlüsselbild davor und zeigt das erste Bild ab dem Ziel. Genau bei fester Bildrate; bei variabler kann ein Schritt
  ein Bild überspringen oder wiederholen. Rückwärts kostet einen Schlüsselbild-Abstand Dekodierzeit. Abspielen beendet
  den Modus.
- **A-B-Wiederholung:** ⋮ › „Schleifenstart A setzen“ → „Schleifenende B setzen“ → „A-B-Schleife beenden“. B vor A
  tauscht, unter 0,5 s Abstand wartet sie weiter auf B. Ein `PlayerMessage` an B (`deleteAfterDelivery = false`)
  springt bildgenau zu A, jedes Mal. Marken und Band im Balken in der Akzentfarbe. Videowechsel löscht die Schleife.
- **Standbild speichern:** ⋮ › „Standbild speichern“: `PixelCopy` aus der `SurfaceView` in Videogröße (höchstens
  3840 px), JPEG 95 nach `Pictures/Ordo` (ab Android 10 über MediaStore, darunter Datei + Medienscan), Snackbar mit
  „Öffnen“. HDR kommt als SDR heraus (PixelCopy-Grenze).
- **Zoom:** Zwei Finger zoomen (1–5×) und verschieben; die Ein-Finger-Gesten bekommen dabei ein Abbrechen, es spult
  also nichts mit. Kurzer Zwei-Finger-Tipp oder die Pille „1,8×“ oben rechts setzen zurück; Videowechsel auch. Gezoomt
  wird über die Größe von `PlayerView` (nicht über eine View-Skalierung, der die SurfaceView nicht sicher folgt),
  darin gilt das Bildformat (Einpassen/Füllen/Strecken) weiter. Gesperrt kein Zoom.
- **Tasten** (Tablet-Tastatur, Chromebook, TV-Fernbedienung): Leertaste/K Abspielen, ←/→ und J/L ± Sprungweite,
  ↑/↓ Lautstärke, F Steuerung ein/aus, M stumm, `,`/`.` Einzelbild. Hat eine Taste den Fokus (Fernbedienung
  navigiert), bleiben Pfeile und Leertaste bei der Navigation; mit Strg/Alt/Meta gar nichts. Gesperrt keine Tasten.

Gerätetest: `e2e/video-seek.sh` (`--write`); Vorschaubild und Zoom sind von Hand zu prüfen (kein Bedienungshilfe-
Knoten, `adb input` kann keine zwei Finger).
