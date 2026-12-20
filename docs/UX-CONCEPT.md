# Lärmwerk – UI/UX-Konzept (Entwurf, 2026-12-20)

Status: Entwurf zur Abstimmung, noch nichts umgesetzt. Grundlage: Screens auf dem Defy (v0.1.2): Home, Messung vorbereiten, Messung läuft.

## 1. Wofür die App da ist (Nutzungssituationen)

| Situation | Häufigkeit | Was zählt |
|---|---|---|
| **A. Es ist gerade laut** (Ventil, Lüftung) | oft, spontan, genervt | Ein Tipp, sofort gespeichert. Details später. |
| **B. Gezielte Messung** (Ort, Stufe, 30–120 s) | regelmäßig, ruhig | Wenig Eingaben, klares Ergebnis, vergleichbar. |
| **C. Auswerten** (Vergleich Stufe/Ort, Verlauf, Export) | gelegentlich, am Schreibtisch | Eine Aussage pro Screen: „Wo ist es wie laut, was hat sich geändert?“ |
| **D. Einrichten** (HA, Kalibrierung, Orte) | selten | Darf versteckt sein, muss aber auffindbar bleiben. |

Daraus folgt: A und B müssen vom Home-Screen aus ohne Suchen erreichbar sein. C und D gehören nicht auf dieselbe Ebene.

## 2. Befunde am aktuellen Stand

**Home**
- Sechs gleich aussehende Textlinks (Einstellungen, Markierungen, Kalibrierung, Hilfe, Export, „In Downloads speichern“). „Export“ und „In Downloads speichern“ sind fast dasselbe. Kein Hinweis, was wichtig ist.
- „Zu laut“ (Situation A) hat dieselbe Optik wie „Vergleich“.
- Die untere Bildschirmhälfte ist leer, der Verlauf der letzten Messungen steht als Zeilentext (`LAeq -80,0 dB(A) relativ`).
- Der Banner „6 unbestätigte Messungen“ hat keine erkennbare Aktion und führt in eine Liste, die selbst nur Rohwerte zeigt.

**Messung vorbereiten**
- „Ort“ und „Stufe“ sind gut als Chips gelöst, aber „Gerät“ als erster Ort ist unklar (heißt: ohne Ort?).
- „Dauer: 0:30 min“ steht als Text da, ohne sichtbaren Regler, daher nicht als änderbar erkennbar.
- Ein Hinweis zu „Wie in HA“ nimmt Platz, obwohl er nur ein Fehlerzustand ist.

**Messung läuft**
- Der Titel „Messung läuft“ steht doppelt (Kopfzeile und Mitte). Oben sind rund 25 % ungenutzt.
- Die große Zahl `-83,5` hat nur eine kleine Einheit darunter. Ohne Kalibrierung sagt sie nichts aus und wirkt wie ein Fehler.
- Der Soundteppich hat keine Farbskala, die Legende ist ein langer Satz.
- Zwei Fortschrittsbalken nebeneinander (Countdown und Messung?) ohne Beschriftung.

**Ganz allgemein**
- Kein Farbkonzept außer Standard-Lila. Pegel (leise/laut) hat keine Farbe, also gibt es keinen Blickfang für „zu laut“.
- Alle Screens sind einspaltig mit Standard-Material3-Abständen, ohne Wiedererkennung.

## 3. Konzept

### 3.1 Navigation: drei Ziele statt Linkliste
Untere Navigationsleiste (Material3 `NavigationBar`) mit **Messen · Verlauf · Mehr**.

- **Messen** (Startseite): Situation A + B.
- **Verlauf**: Messungen und Markierungen auf einer Zeitachse (Situation C), mit Filter Orte/Stufen. Der Vergleich hängt hier als Umschalter „Liste | Vergleich“.
- **Mehr**: Einstellungen, Kalibrierung, Orte, Hilfe, Export (ein Eintrag mit zwei Aktionen: Teilen, In Downloads speichern), Diagnose.

Die Messung selbst läuft als Vollbild ohne Leiste (nichts Ablenkendes), das Ergebnis ebenfalls.

### 3.2 Messen (Startseite)
```
┌─────────────────────────────┐
│ Lärmwerk                    │
│ ┌─────────────────────────┐ │
│ │ Zuletzt: Schlafzimmer   │ │   Statuskarte der letzten Messung
│ │ 38 dB(A)  ● ruhig       │ │   (Ort, Pegel, Ampel, Zeit, mini Spektrum)
│ │ Normal · gestern 21:40  │ │
│ └─────────────────────────┘ │
│                             │
│ ┌─────────────────────────┐ │
│ │  ⚠  ZU LAUT             │ │   große Fläche, Warnfarbe, 1 Tipp
│ └─────────────────────────┘ │
│ ┌─────────────────────────┐ │
│ │  ●  Messung starten     │ │   Hauptaktion
│ └─────────────────────────┘ │
│  Zuletzt genutzt: [Schlafzimmer · Normal · 2 min]  ← 1-Tipp-Wiederholung
│                             │
│  6 unbestätigt  ›           │   dezente Zeile, nur wenn n > 0
└─────────────────────────────┘
```
- **„Zu laut“** wird zur größten Fläche, in Warnfarbe, mit Toast und Rückgängig-Snackbar („Gespeichert. Details ergänzen“).
- **Wiederholen-Chip** startet mit den zuletzt gewählten Werten sofort den Countdown und spart den Vorbereitungs-Screen.
- Statuskarte nutzt die vorhandenen Daten, kein neues Modell.

### 3.3 Messung vorbereiten (als Bottom Sheet statt eigener Screen)
Ort und Stufe als Chips (wie jetzt), Dauer als sichtbarer Regler mit Voreinstellungen (30 s · 60 s · 120 s), „Messung starten“ unten festgepinnt. Der HA-Hinweis erscheint nur als kleines Icon am Chip „Wie in HA“. Ort „Gerät“ heißt künftig „Ohne Ort“.

### 3.4 Messung läuft
```
┌─────────────────────────────┐
│ Schlafzimmer · Normal       │   Kontextzeile (statt doppeltem Titel)
│                             │
│          47                 │   große Zahl, nur ganze dB
│       dB(A) · Fast          │   + Chip „unkalibriert“ (Tipp → Erklärung)
│  ▁▂▃▅▆▅▃▂▁▁▂  (Pegelverlauf)│   Mini-Linie der letzten 30 s
│ ┌─────────────────────────┐ │
│ │      Soundteppich       │ │   größer, mit Farbskala (leise→laut)
│ └─────────────────────────┘ │
│  ━━━━━━━━━━━━○───  0:21     │   EIN Fortschrittsbalken
│  [   Abbrechen   ]          │
└─────────────────────────────┘
```
- Pegelfarbe: grün < 35, gelb < 45, orange < 55, rot darüber (Schwellen aus den Einstellungen, nur bei kalibrierten Messungen; sonst neutral grau mit Hinweis).
- Bildschirm bleibt an, Quer- und Hochformat unterstützt (Teppich nimmt dann die Breite).

### 3.5 Ergebnis
Oben die Aussage in einem Satz („Ruhig: 38 dB(A), Nachtgrenze 30 dB(A) um 8 dB überschritten“), darunter Ort/Stufe/Zeit, dann Kennwerte (LAeq, LA95, LAmax) als Kacheln, das Terzspektrum, die Töne (`tonalBands`) als Hinweiszeile. „Speichern“ als Hauptknopf, „Verwerfen“ als Textaktion. Das ist die einzige Stelle, die „unbestätigt“ erzeugt.

### 3.6 Verlauf und Vergleich
Liste mit Zeilen im Format `Ort · Stufe` links, Pegel mit Farbpunkt rechts, Zeit klein. Markierungen („Zu laut“) erscheinen als eigene Zeilen mit Warnsymbol, damit die Zeitleiste vollständig ist. Der Vergleich nutzt dieselben Farben (Delta zum Hintergrund, aus L7).

### 3.7 Visuelles System
- **Farben:** Neutrale Flächen (hell und dunkel), eine Akzentfarbe für Aktionen (Blau-Teal statt Standard-Lila), eine Pegel-Skala (grün/gelb/orange/rot) nur für Messwerte, eine Warnfarbe nur für „Zu laut“. Dunkles Theme ist wichtig, weil die App nachts in Schlafzimmern benutzt wird.
- **Typografie:** Zahl groß (Display), Beschriftungen klein und ruhig; Einheit immer neben der Zahl.
- **Abstände:** 8-dp-Raster, Karten mit 16 dp Radius, Touchflächen ≥ 48 dp (Hauptaktionen 64 dp).
- **Texte:** kurze Sätze, Fachwörter (LAeq, Fast) nur in Details und in der Hilfe erklärt.

## 4. Umsetzungsstufen (Vorschlag)

| Stufe | Inhalt | Risiko | Aufwand |
|---|---|---|---|
| **U1** | Home neu (Statuskarte, große „Zu laut“-Fläche, Wiederholen-Chip), „Mehr“-Menü statt Linkliste, Theme (Akzent, Dunkel) | gering, nur UI | ca. 1 Tag |
| **U2** | Messscreen straffen (eine Kontextzeile, Pegelfarbe, Mini-Verlauf, Teppich mit Skala, ein Balken) | gering | ca. ½ Tag |
| **U3** | Bottom-Sheet für „Messung vorbereiten“, Dauer-Regler mit Presets | mittel (Navigation) | ca. ½ Tag |
| **U4** | Navigationsleiste, Verlauf mit Markierungen und Vergleich | mittel (Navigation, Tests) | ca. 1 Tag |
| **U5** | Ergebnis mit Kernaussage und Kacheln | gering | ca. ½ Tag |

Jede Stufe wird einzeln gebaut, getestet, auf dem Defy per Screenshot geprüft und kann einzeln als Release ausgeliefert werden. Messung, DSP, Datenbank und Export bleiben unverändert.

## 5. Offene Entscheidungen (Empfehlung jeweils fett)
1. Navigation: **Leiste unten (Messen · Verlauf · Mehr)** oder weiterhin Home mit Karten?
2. Dunkles Theme: **System folgen, mit Nachtmodus-Option**, oder nur hell?
3. Pegelschwellen für die Ampel: **Standardwerte (35/45/55 dB(A)) und in den Einstellungen änderbar**, oder feste Werte?
4. Reihenfolge: **U1 → U2 zuerst** (sichtbarster Gewinn), dann U3–U5.
