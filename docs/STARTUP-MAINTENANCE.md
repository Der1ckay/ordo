# Start-Wartung (#261, #262)

Die vier gemeldeten Zugriffe werden ohne Änderung an StrictMode behandelt:

- `LauncherIcons.icon` lädt direkt die Mipmap-Ressource des jeweiligen Alias. Der PackageManager muss dafür nicht
  erneut das APK laden. Der gewählte Farbwert bleibt unverändert; jede Kombination wird gegen das Manifest geprüft.
- `CommandDesign.current` wartet bei Debug-Builds auf das Öffnen und vollständige Laden von `ai_debug` auf
  `Dispatchers.IO`. Release-Builds öffnen diese Datei nicht. Vorschau, Debug-Auswahl und Adapter bleiben erhalten;
  jeder Aufruf liest die aktuelle Auswahl. Das Sheet bindet seine Bedienelemente erst danach.
- `VideoDelayStore.load` öffnet und lädt die Präferenzen auf IO, bevor der Player gebaut wird. Beim ersten Ton gilt
  damit bereits der gespeicherte Versatz des Ausgabegeräts. Lesen und Schreiben danach benutzen dieselbe geladene
  SharedPreferences-Instanz; Änderungen sind sofort im Speicher sichtbar. Ein gestoppter Bildschirm wartet auf
  STARTED, ein zerstörter verwirft den Start. Während des Ladens bleibt der Wiederherstellungszustand erhalten.
- `OnboardingActivity.isDone` wartet ebenfalls auf IO. Home fügt sein Fragment erst nach der Entscheidung bzw.
  nach Rückkehr aus der Einführung hinzu. Ob die Einführung schon geöffnet ist, gehört zum gespeicherten Zustand.

`loadPreferences` wartet sowohl auf den Dateipfad-Lookup als auch auf das vollständige XML-Laden (`all`). Ein
bloßer Hintergrund-Preload garantiert diese Reihenfolge nicht. Neue Einstellungen oder Bibliotheken gibt es nicht.

Die JVM-Tests prüfen Threadwechsel, Abbruch während des Ladens, gespeicherte Einführungsflags, KI-Auswahl samt
Adapter und Release-Grenze, sofort sichtbare Änderungen am gerätebezogenen Tonversatz sowie alle Icon-Ressourcen.
Sie ersetzen keine Messung des ersten Frames oder Android-Lebenszyklustests auf einem Gerät.

Die Geräteprüfung `video-sound.sh` akzeptiert die vollständigen englischen und deutschen Texte für Ordo-Abmischung,
System-Raumklang, wegen Effekten zurückgehaltenen System-Raumklang und virtuellen Kopfhörer-Raumklang. Bei eingeschaltetem Dialog-Verstärker darf
kein System-Passthrough-Text erscheinen. Die Schalter werden ausdrücklich ein- bzw. ausgeschaltet, statt einen
unbekannten gespeicherten Zustand umzudrehen. `video-dialog-isolate.sh` und `ai-show.sh` teilen die Prüfung des
DEBUGGABLE-Paketflags; die Isolation meldet auf Beta/Release `SKIP: needs a debug build`, bevor sie Testdateien anlegt.
Die Texte stehen in diesem Checkout in `values/video_sound_strings.xml`, `values-de/video_sound_strings.xml`
und den beiden entsprechenden `headphones_strings.xml`.

Noch auf Geräten zu prüfen: Kaltstart mit StrictMode, frische Einführung ohne Home-Flash, gespeicherte Icon-Farben,
KI-Overrides, Rotation/Prozessneustart während des Ladens, Versatz beim ersten Ton und nach Ausgabegerätewechsel;
außerdem die beiden Video-Skripte auf Debug und Beta. Es wurde hier kein Gerät benutzt und keine Startzeit gemessen.
