# Bilder-Galerie

Die Kachel **Bilder** auf der Startseite öffnet eine eigene Galerie mit den Bereichen **Zeitleiste** und **Alben**. Sie liest Bilder aus der gemeinsamen
MediaStore-Ansicht für alle eingebundenen Speicher, zeigt die neuesten zuerst und lädt die Vorschaubilder über
Ordos vorhandene Coil-Konfiguration. Gespeicherte Bildbearbeitungsrezepte werden auf die Vorschaubilder angewandt;
bearbeitete Bilder tragen in der Zeitleiste das zugängliche Symbol **Bearbeitet**. Ohne lokale Datei-Auflösung
(etwa bei einem Content-URI ohne MediaStore-Dateipfad) bleibt das Vorschaubild unverändert. Während ein Vorschaubild
lädt, bleibt die Kachel eine ruhige Oberfläche; schlägt das Laden fehl (fehlende, unlesbare oder beschädigte Datei),
zeigt dieselbe abgerundete Kachel ein zentriertes `broken_image`-Symbol in `onSurfaceVariant`, mit TalkBack-Hinweis
**Vorschau nicht verfügbar**, ohne Dateinamen-Text in der Kachel.

## Zeitachse

- Maßgeblich ist `DATE_TAKEN`. Fehlt der Wert oder ist er `0`, verwendet die Galerie
  `DATE_MODIFIED * 1000`.
- Die Tagesgrenzen richten sich nach der aktuellen Zeitzone des Geräts.
- Heute und gestern haben kurze Überschriften. Die folgenden 30 Tage werden nach Tag mit Wochentag und Datum
  gegliedert; ältere Bilder stehen unter Monatsüberschriften.
- Die Reihenfolge ist absteigend nach dem ermittelten Zeitpunkt. Bei gleichem Zeitpunkt bleibt die Reihenfolge
  aus MediaStore stabil.

Die Spaltenzahl folgt der verfügbaren Breite. Der vorhandene Schnellscrollbalken zeigt beim Ziehen den Monat des
sichtbaren Abschnitts. Ein Bild öffnet den eingebauten Bildbetrachter; dessen Wischliste hat dieselbe Reihenfolge.
Wie in der normalen Dateiliste wird die an den Betrachter übergebene Liste auf ein Fenster von 200 Bildern um das
gewählte Bild begrenzt, damit Androids Größenlimit für Activity-Daten nicht überschritten wird.

## Alben

Jeder von MediaStore gemeldete Bildordner ist ein Album. Die Identität besteht aus `BUCKET_ID`, Speicher und – ab
Android 10 – `RELATIVE_PATH`; gleich benannte Ordner an verschiedenen Pfaden bleiben dadurch getrennt. Eine Karte
zeigt das neueste Bild, den Ordnernamen und die Bildzahl. Camera/DCIM steht zuerst, danach Screenshots, anschließend
folgen die übrigen Alben nach dem Zeitpunkt ihres neuesten Bildes. Ein Album verwendet dieselbe datierte Ansicht
wie die Zeitleiste. Der Betrachter wischt nur durch die Bilder dieses Albums.

Die Startseite zeigt zusätzlich eine Kachel **Screenshots**, wenn `DCIM/Screenshots` oder `Pictures/Screenshots`
vorhanden ist. Sie öffnet den ersten vorhandenen Ordner; `DCIM/Screenshots` hat Vorrang.

## Suche

Die Suche im Werkzeugbalken filtert ohne Beachtung von Großschreibung und Akzenten nach einem Teil des Dateinamens.
Erkannte Datumsangaben werden stattdessen als lokaler Zeitraum in der aktuellen Gerätezeitzone ausgewertet:

- Tag: `10.12.2026`, `10. Dezember`, `heute`, `gestern` sowie die englischen Wörter
- Monat: `Dezember 2026` oder `12/2026`
- Jahr: `2025`
- Bereich: `1.12.–10.12.2026`

Deutsche und englische Monatsnamen werden erkannt; numerische Formen funktionieren unabhängig von der Sprache.
Ungültige Datumsangaben bleiben eine normale Namenssuche. Treffer erscheinen in derselben datierten Ansicht und
bilden zugleich die Wischliste des Betrachters.

## Formate

Die Galerie und die Dateiliste verwenden denselben Coil-Loader. Für HEIC/HEIF, AVIF und JPEG XL prüft er den
Dateiinhalt statt nur Endung oder MIME-Typ. Androids Plattformdecoder bleibt der erste Weg; nur wenn eine kleine
Probe nicht dekodiert werden kann, greift der native Fallback. Der Bildbetrachter schickt diese Formate nicht an
den Kacheldecoder, der sie nicht unterstützt, und begrenzt die Fallback-Dekodierung auf 4096 Pixel je Kante.

## Aktualisierung und Zugriff

Solange die Galerie sichtbar ist, beobachtet sie MediaStore Images. Viele Meldungen beim Kopieren oder Löschen
werden mit derselben gedrosselten Aktualisierung wie auf der Startseite zusammengefasst. Ohne Speicherzugriff
erscheint statt der Galerie die bekannte Freigabe-Aktion. Das Überlaufmenü **Als Liste anzeigen** öffnet weiterhin
die bisherige Bilder-Dateiliste.

Die Oberfläche verwendet die gemeinsamen Theme-Attribute und Insets-Helfer. Damit folgt sie hellem, dunklem und
schwarzem Modus sowie sowohl der Material-Components- als auch der Material-3-Theme-Familie.
