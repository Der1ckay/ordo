# Ordo – Maßsystem: der Goldene Schnitt

Stand: 17.11.2026, Vorgabe von Belkis: „Der goldene Schnitt soll sich über alles ziehen – ganz Ordo.“

Ordo misst alle eigenen Abstände, Größen, Proportionen und Rundungen mit dem Goldenen Schnitt φ ≈ 1,618. Praktisch
heißt das: die Fibonacci-Reihe in dp, in der jeder Schritt etwa das φ-fache des vorigen ist. Die Werte stehen als
Ressourcen in `app/src/main/res/values/dimens_phi.xml`; Layouts nutzen nur diese, keine freien Zahlen.

## Die Reihe

| Ressource | dp | Rolle |
|---|---|---|
| `phi_3` | 3 | Haarabstände (Indikator unter einem Knopf) |
| `phi_5` / `space_related` | 5 | Zusammengehöriges: Symbol und Beschriftung, Titel und Info-Text |
| `phi_8` / `space_item` | 8 | Zeilen und Bedienelemente einer Gruppe |
| `phi_13` / `space_card_v` | 13 | Innenabstand von Karten senkrecht |
| `phi_21` / `space_card_h`, `space_gutter` | 21 | Innenabstand waagrecht, Abstand zwischen Karten, Bildschirmrand |
| `phi_34` / `space_section` | 34 | Abstand zwischen Abschnitten; Symbolfeld einer Zeile |
| `phi_55` | 55 | Mindesthöhe einer Zeile, Kachelhöhe |
| `phi_89` | 89 | Kachelbreite, Mindesthöhe einer Karte |
| `phi_144` … `phi_987` | 144–987 | große Flächen; `phi_610` = Inhaltsbreite auf großen Bildschirmen (377 × φ), `phi_987` = größte Breite des Klang-Blatts auf Tablets |

Rundungen: 8 · 13 · 21 · 34 dp (klein, mittel, groß, sehr groß).

## Proportionen

- Kacheln, Vorschaubilder und Bühnen (z. B. die Equalizer-Bühne) haben das Seitenverhältnis φ : 1.
- Zweispaltige Ansichten auf Tablets teilen 61,8 % : 38,2 % (Hauptinhalt : Nebeninhalt), nicht 50 : 50.
- Eine Karte, die neben einer zweiten steht, ist entweder gleich breit (Raster) oder φ-mal so breit – nie beliebig.

## Schrift

Die Schriftgrößen bleiben die von Material 3 (12, 14, 16, 22, 24, 28 sp …): Nutzer stellen sie in Android größer,
und die Barrierefreiheit hängt an diesen Stufen. Ihr Verhältnis zueinander liegt nahe √φ ≈ 1,27 (12 → 16 → 22 → 28).
In jeder Zeile gibt es genau zwei Ebenen: Titel 16 sp (bodyLarge), Info-Text 12 sp (bodySmall, gedämpfte Farbe)
direkt darunter, höchstens zwei Zeilen, nie unter einem Bedienelement. Silbentrennung ist aus; ein Wort wird nie geteilt.

## Grenzen

- Fremde Bausteine (Android-Systemdialoge, Material-Standardzeilen der Einstellungen) behalten ihre Maße, solange sie
  nicht durch eigene ersetzt werden.
- Edge-to-edge: Kopfzeilen wachsen um den oberen Statusleisten-/Ausschnitt-Inset. Scrollende Inhalte behalten ihren
  vorhandenen unteren Innenabstand und addieren den Navigationsleisten-Inset bei `clipToPadding=false`; schwebende
  Aktionen addieren denselben Inset zu ihrem vorhandenen unteren Rand. Flächige Inhalte wie PDF-Seiten bleiben an
  den seitlichen Bildschirmkanten und bekommen dort keinen pauschalen Root-Inset.
- Tippflächen bleiben mindestens 48 dp, auch wenn das sichtbare Element auf der Reihe 34 dp groß ist. `TouchTargetTest`
  prüft jedes Layout: Taste, Schalter, Häkchen, Chip oder klickbare Ansicht unter 48 dp braucht `minWidth`/`minHeight`
  von 48 dp (0 dp mit Gewicht ausgenommen).
- Nie nur Text: Aktionstasten tragen ein Material-Symbol (Rounded, `utils/material-symbols.py`), z. B. „Ansehen“ (Auge),
  „Löschen“ (Papierkorb), „Zugriff erlauben“ (offenes Schloss), „Zurücksetzen“ (Pfeil im Kreis).
- Zuletzt verwendete Dateien: Name einzeilig; ist er länger, endet er mit „…“, nie mitten im Wort
  umbrochen. Langes Drücken (auch als benannte TalkBack-Aktion) öffnet das Dateimenü mit „Im Ordner zeigen“,
  Öffnen mit, Teilen, Kopieren, Verschieben, Umbenennen, der vorhandenen Löschbestätigung und Eigenschaften.
  „Im Ordner zeigen“ öffnet die normale Dateiliste, scrollt zur Datei und wählt sie aus.

## Umstellung, Bildschirm für Bildschirm

1. Musik-Player und Klang-Blatt
2. Startseite
3. Einstellungen (eigene Zeilen, Auswahl-Dialoge)
4. KI-Blatt
5. Dateiliste und Seitenmenü
6. Speicheranalyse, Tresor, Sicherung

Jeder Schritt: Abstände auf die Reihe umstellen, auf Telefon (412 dp) und Tablet hochkant und quer messen
(Symbol-Text-Versatz, Kanten), die automatischen Prüfungen laufen lassen, Bilder vorher/nachher.

### Startseite (umgestellt)

- Abstände, Größen und Rundungen der Startseite nehmen nur noch die φ-Reihe: Bildschirmrand 21 dp (Listenrand
  `phi_13` + Kartenrand `phi_8`), Abschnitte 34 dp, Karteninnenrand 13/21 dp, Kacheln 8 dp.
- Kategorie-, Schnellzugriff- und „Zuletzt“-Kacheln sind φ : 1 breit zu hoch (`PhiTileCardView`, `PhiImageView`); braucht
  der Inhalt mehr Höhe (große Schrift, schmales Telefon), wächst die Kachel mit, statt etwas abzuschneiden.
- Speicherkarte: Beschriftung zu Prozentwert 61,8 : 38,2; „Öffnen“ und „Analysieren“ bleiben gleich breit.
- Zwei-Tasten-Zeilen (Speicherkarte, „Abspielen“/„Zufällig“ in Ordo Musik): eine Zeile, Schrift 14 → 12 sp; passt ein Wort
  dann noch nicht, entfallen die Symbole, danach stehen die Tasten untereinander. Nie ein Umbruch im Wort (`ActionRowFit`).
- Rundungen: Karten 21 dp, Kacheln 13 dp, Suchleiste 21 dp (Höhe 48 dp bleibt). Keine Silbentrennung auf der Startseite.
- Kategorien bleiben auf Handys dreispaltig. Ab 600 dp bestimmt eine Mindestbreite von 148 dp die Spaltenzahl, höchstens
  sechs Spalten: 924 dp ergeben fünf, 1480 dp sechs. Dadurch stehen die neun Kategorien auf Tablets in mehreren ruhigen
  Reihen und zeigen wie auf dem Handy immer Name sowie Anzahl und Größe.
- „Zuletzt verwendet“ nutzt auf Tablets dieselbe Mindestbreite (höchstens acht Spalten) und bis zu zwei Namenszeilen;
  auf Handys bleiben vier Spalten und eine Namenszeile.
- „Zuletzt verwendet“ im Raster: zwei Zeilen, unter 480 dp Höhe (Handy quer) eine, damit Kategorien auf dem Schirm bleiben.
- Titel in Kacheln bleiben bei 14 sp (Subtitle2), damit „Dokumente“ auf 360 dp nicht abgeschnitten wird.

### Einstellungen (umgestellt)

- Alle Einstellungsseiten und ihre Suchergebnisse sind auf großen Fenstern als zentrierte, höchstens 840 dp breite
  Spalte gesetzt. Dazu gehören „Eingebaute Apps“, Standardordner und Lesezeichenordner; auch Trennlinien enden an der
  Spaltenkante. Unter 840 dp füllt die Spalte wie bisher die Fensterbreite.
- Gilt nur für Ordos eigene Zeilen: Kopf „Akzentfarbe“, Kategoriezeilen der Übersicht, Auswahl-Dialoge mit Bildern.
  Die Standardzeilen von AndroidX behalten ihre Maße.
- Akzentfarben: sichtbarer Kreis 34 dp in einer 55-dp-Tippfläche (≥ 48 dp), Auswahlring 3 dp stark im Abstand von
  3 dp zum Kreis; Farbvorschau 144 × 89 dp (φ : 1). Abstände 8 / 13 / 21 dp.
- Auswahl-Dialoge: Bildfläche 89 × 55 dp (φ : 1, Rundung 13 dp), Zeilenrand 21 dp waagrecht und 13 dp senkrecht,
  Auswahlrahmen 3 dp mit Rundung 21 dp.
- Kategoriezeilen: Symbolfeld 34 dp, Zeilenrand 21/13 dp, Mindesthöhe 55 dp, Titel 16 sp, Info-Text 12 sp (Caption).
- Ausrichtung: die Symbolspalte des Akzent-Kopfes bleibt 56 dp breit wie `icon_frame` der AndroidX-Zeilen, damit
  Symbole und Textkante mit den Standardzeilen fluchten. Der erste Farbkreis beginnt deshalb 45,5 dp (56 − (55 − 34) / 2)
  nach dem Zeilenrand und die Vorschau bei 56 dp: diese beiden Werte folgen der AndroidX-Kante, nicht der Reihe.
- Keine Silbentrennung, höchstens zwei Ebenen (Titel, Info-Text). Nicht gemessen: noch kein Lauf von
  `e2e/settings-visual.sh` und kein Versatz-Messwert nach der Umstellung.

### Papierkorb

- Der leere Zustand besteht aus einem 96-dp-Tonkreis in `colorSurfaceContainerHigh` mit 40-dp-Symbol, dem Titel in
  Title Large und einem höchstens 360 dp breiten Hinweis in Body Medium. 21 dp trennen Symbol und Titel, 13 dp Titel
  und Hinweis. Der Hinweis nennt die gewählte Aufbewahrung (7, 30 oder 90 Tage) oder „Nie“.

### KI-Blatt (umgestellt)

- Blattrand 21 dp, unten 34 dp; Karten 21/13 dp, Abstände 5/8/13/21 dp. Kugeln: Kopf 55, Denken 89, Einrichtung 144 dp
  (unter 480 dp Höhe 55 dp, ohne die drei Prüfzeilen, damit der Download auf dem Schirm bleibt).
- Symbole 34 dp (Innenrand 5 dp); Tasten und Prüfzeilen mindestens 55 dp hoch, Eingabefeld und Tasten mit Rundung 34 dp.
- Info-Texte (Untertitel, Route, Nachricht, Dateiliste, Notiz) 12 sp in der zweiten Textfarbe; keine Silbentrennung
  (auch im TextSwitcher aus `CommandSheetFragment`).
- `ai_glass_card` hat jetzt Rundung 21 dp; die Karte teilen sich Einführung und Startseitenkarten (`Widget.Ordo.*`).
- Nicht gemessen: kein Lauf auf einem Gerät; Unschärferadius (28) und Haarlinien der Chips bleiben.

### Dateiliste und Seitenmenü (umgestellt)

- Listenzeile: mindestens 55 dp (wächst bei zwei Zeilen), Symbolfeld 55 dp (Tippfläche) mit sichtbarem Symbol 34 dp,
  Info-Text 12 sp, Menü-Taste 48 dp. Auswahl in Dateiliste, Galerie und Video nutzt dasselbe gut sichtbare grüne Häkchen
  (28 dp, weißer Kontrastring) statt einer Umrandung oder Bildüberlagerung; der Tresor behält Position und Aufbau seines
  Auswahlkreises und verwendet dasselbe Häkchen.
- Das Ansichts-/Sortiermenü ist in „Ansicht“, „Größe“, „Sortieren nach“, „Reihenfolge“ und „Weitere Optionen“ gegliedert.
  Ansicht, Größe und Sortierkriterium sind jeweils einfache Auswahlgruppen; aufsteigend/absteigend nutzt Richtungspfeile,
  „Ordner zuerst“ und „Nur für diesen Ordner“ bleiben unabhängige Schalter.
- Raster: Vorschaubild φ : 1 (1,618; bisher 1,78), Rundung 8 dp, Rand 21/13 dp; kompaktes Raster bleibt quadratisch.
  Namenszeile mindestens 55 dp. Größen `FileItemSize`: 55/34, 68/34, 89/34 dp Zeile/Symbol, Spalten 89/120/180 dp
  (vier/drei/zwei Spalten bei 411 dp bleiben).
- Seitenmenü: Zeile 55 dp, Symbol **24 dp sichtbar in einem 34-dp-Feld**, Auswahl-/Ziehfläche Rundung 34 dp
  (`phi_radius_xl`), Kopf mit 34-dp-Symbol, Textkante des Kopfes fluchtet mit den Einträgen.
- `ordo_row_ripple` hat Rundung 21 dp (gilt auch für Einstellungs- und Analysezeilen). Keine Silbentrennung.
- Nicht gemessen: Symbol-Text-Versatz im Menü, Zeilenhöhen auf dem Gerät.

### Speicheranalyse, Tresor, Sicherung (umgestellt)

- Karten der Analyse: Rand 21/13 dp, Abstand 21 dp, Rundung 21 dp; Titel und Untertitel (12 sp, zweite Textfarbe) in
  zwei Ebenen, keine Silbentrennung. Ring, Karte und Wachstum 233 dp; Ringstärke 21 dp; Treemap-Rundung 8 dp.
- Zeilen: mindestens 55 dp, Symbolfeld 34 dp (Innenrand 5), Name zu Größe 61,8 : 38,2, Fortschrittsbalken 5 dp.
- Zwei Spalten breiter Bildschirme bleiben **gleich breit**: die Ordnerkarte braucht die „daneben“-Breite.
- Tresor: Hinweis mit 34-dp-Symbolfeld, Sperrbild 89 dp; Dateiraster mit 4 dp Innenabstand je Kante (gleicher Abstand
  horizontal und vertikal); Ordnername im Erstellungsdialog horizontal und vertikal zentriert. Filter, Root-Plus und
  Unterordner-Plus haben 48-dp-Tippflächen; die sichtbaren Symbole und Filterflächen bleiben in ihrer bisherigen Größe.
  Sicherung: Zeilen mindestens 55 dp, Symbolfeld 34 dp,
  Ränder 21/13 dp, Info-Texte 12 sp.
- Unverändert: Zeichenlogik der Diagramme, `ScanProgressView` (Ringstärke 16 dp), Diagramm-Festformate (Breite im XML
  unbekannt, daher kein φ : 1). Nicht gemessen: kein Gerätelauf, kein `e2e/`-Lauf.

### Dialoge, Formulare und Rest (umgestellt)

- Die übrigen 25 Layouts (Dialoge wie Ordner anlegen, Umbenennen, Archiv, Rechte; Server-Formulare SMB/SFTP/FTP/WebDAV;
  Begrüßung, Brotkrumen, Auswahlleiste, Texteditor, Rechtliches) nehmen die Reihe nach Rolle: 4/6 → 5, 12 → 13,
  16 → 13 senkrecht und 21 waagrecht, 20/24 → 21, 28/32 → 34.
- Damit stand bei der Umstellung in `res/layout/` kein Abstand mehr außerhalb der Reihe.

### Musik-Player und Klang-Blatt (auf die gemeinsamen Ressourcen umgestellt)

- Die `klang_*`-Maße verweisen jetzt auf `phi_*` aus `dimens_phi.xml` (26 von 41 Werten), statt eigene Zahlen zu führen.
- Bewusst außerhalb der Reihe bleiben abgeleitete Werte: halbe und negative Rasterabstände (10,5 / −21 dp),
  Symbole 24 dp (Material-Raster) und 20 dp (Symbol der −/+-Tasten), Tippfläche 48 dp, Innenrand der −/+-Tasten 7 dp
  ((48 − 34) / 2), die Textkante 42 dp (34 dp Symbolspalte + 8 dp), der halbe Kartenabstand 17 dp (34 / 2), die
  Mindestbreite einer Spalte 320 dp und die Kurvenhöhe 160–300 dp, die der Code nach der Bühne φ : 1 begrenzt.
- Telefonbreite (S21 Ultra, 17.11.2026): Zeilentitel dürfen zwei Zeilen haben statt abgeschnitten zu werden
  („Vorverstärkung“, „Beim Verbinden von Kopfhörern fortsetzen“). Der Einschlaf-Timer steht in zwei gleich breiten
  Reihen zu je drei Knöpfen, damit „Titelende“ nie hinter dem Rand verschwindet.
