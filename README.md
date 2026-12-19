<p align="center">
  <img src="bilder/TAG-Stock.jpg" alt="TagStock" width="360">
</p>

# TagStock

Native Android-App (Java) zur Lagerverwaltung mit Barcode-, QR-Code- und
NFC-Erfassung. Kein WebView, keine Webanwendung – reines Android-SDK mit Views,
Room und CameraX.

Dazu gehört ein **optionaler Server** (`server/`) für mehrere Geräte: gemeinsamer
Bestand, Teams mit Rollen, Leih-Anfragen und die Artikelbilder – mit eigener
**Oberfläche im Browser**, um den Bestand auch ohne Handy zu pflegen. Ohne
Server läuft die App vollständig allein auf dem Gerät.

| Ich will … | Hier entlang |
|---|---|
| die App installieren oder aktualisieren | [UPDATE.md](UPDATE.md) |
| den Server auf Unraid einrichten | [server/INSTALL-UNRAID.md](server/INSTALL-UNRAID.md) |
| wissen, was der Server kann | [server/README.md](server/README.md) |
| sehen, was sich geändert hat | [changelog/](changelog/) |

## Funktionen

### Bestand
- Ein Artikel hat **genau einen Status**: vorhanden, nicht vorhanden, verliehen,
  verbraucht oder ausgelagert. Keine Stückzahlen.
- Felder: Bezeichnung, Beschreibung, Kategorie, **Standort** und **Lagerort**
  (Regal, Fach, Kiste), Kennung, Bild, Rückgabedatum und Scan-Warnung.
- Die Zahlenleiste oben zeigt die Verteilung nach Status und filtert auf
  Fingertipp. Dazu Suche, Kategorie- und Standortfilter, kombinierbar.
- Banner für **überfällige** Ausleihen und für Artikel, die zu lange nicht
  gescannt wurden (Warnschwelle je Artikel: halbjährlich, jährlich, alle zwei
  Jahre oder nie).
- **Sortierung** wählbar: Name A–Z (Vorgabe), Standort, Menge (wenig zuerst)
  oder zuletzt geändert. Die Wahl bleibt gespeichert; die Suche wartet einen
  Wimpernschlag, bis man fertig getippt hat.
- **Orte**: der Bestand als Baum – Werkstatt → Regal A → IKEA-Box → Inhalt,
  mit Anzahl je Ebene.
- **Mehrfachauswahl**: Status setzen, Standort ändern, Etikettenbogen als PDF.

### Menge und Verpackungseinheit
Jeder Artikel hat eine Stückzahl. Wer nur ein Stück von etwas hat, sieht keine
Zahl – erst ab zwei wird sie angezeigt.

Für Sachen im Pack – etwa ein Shelly 1 Gen4 im 4er-Pack – lässt sich
**Verpackungseinheit** einschalten. Dann zählt die Menge die **vollen**
Packungen, und angebrochene stehen **einzeln** daneben, jede mit eigenem Rest;
mehrere dürfen offen sein. Angezeigt wird groß die Packungszahl und klein
darunter die Einzelteile insgesamt.

**Entnehmen** und **Zugang** sind zwei Knöpfe in der Artikelansicht, Vorgabe
immer 1 und über − / + oder Eintippen änderbar. Bei Packungen wird zuerst die
angebrochene geleert, dann die nächste angebrochen; *Zugang* zählt dabei
Packungen, sonst Stück. Fällt der Bestand auf 0, wird die Zahl rot und der
Status wandert auf *nicht vorhanden* – kommt etwas herein, wieder zurück.
Nach jeder Buchung bietet die App ein paar Sekunden lang **Rückgängig** an.

Mit einem **Mindestbestand** (in Stück) kommt ein Artikel auf die
**Einkaufsliste**, sobald weniger da ist: oranger Hinweis oben in der Liste,
orange Zahl am Artikel, und die Liste lässt sich per WhatsApp, Mail & Co.
teilen. Verliehenes und Behälter zählen nicht mit.

### Behälter – ein Lager im Lager
Eine Ikea-Box, eine Schublade, ein Regal: Wer etwas wegstellt, legt es als
**Behälter** an und klebt ihm eine eigene Kennung auf – NFC-Tag oder Barcode.
Danach lässt sich hineinräumen.

- **Hinzufügen hat zwei Bereiche:** oben umschalten zwischen **Geräte & Co.**
  (mit Menge, Verpackung, Mindestbestand) und **Behälter & Boxen** (mit Art –
  Box, Schublade, Regal … – und Pflicht-Kennung, ohne Menge). Neue Boxen warnen
  nicht, wenn sie lange nicht gescannt wurden; nach dem Anlegen bietet die App
  gleich *„Einräumen“* an. Der zuletzt gewählte Bereich bleibt, damit sich
  mehrere Boxen hintereinander anlegen lassen.
- Bei Geräten & Co.: die Auswahl *„Liegt in"* – wahlweise durch Scannen des
  Behälters. **Standort und Lagerort kommen dann vom Behälter** und sind im
  Formular gesperrt; zieht die Box um, zieht ihr Inhalt mit (auch Schubladen in
  der Box). Behälter selbst haben weder „Liegt in“ noch einen Status.
- In der Detailansicht eines Behälters steht sein **Inhalt**; ein Tipp springt
  hinein. Über *„Etwas einräumen"* scannt man Gegenstand für Gegenstand direkt
  hinein.
- In der Liste sind Behälter mit ▦ gekennzeichnet; bei allem Eingeräumten steht
  „in Ikea-Box blau" statt des Lagerorts.
- Behälter dürfen **ineinanderstecken** – nur nicht im Kreis: Eine Box in ihre
  eigene Schublade zu legen, wird gar nicht erst angeboten.
- Ein Behälter braucht eine eigene Kennung – sie klebt am Möbel und ist das,
  was beim Einräumen gescannt wird. Bekommt er eine neue, zieht sein Inhalt mit;
  verschwindet er, wird sein Inhalt frei statt unauffindbar.

### Kennungen und Scannen
- Je Artikel eine Kennung – NFC-Tag oder Barcode/QR –, **eindeutig** im Bestand.
  Ist sie vergeben, zeigt die App, zu welchem Artikel sie gehört.
- **Barcodes** (EAN-8/13, UPC-A/E, Code 39/128, ITF, PDF417, Aztec, Data Matrix …)
  und **QR-Codes** über die Kamera (CameraX + ML Kit, arbeitet offline).
- **NFC-Tags** parallel über den Reader-Mode: gelesen werden Tag-UID und, falls
  vorhanden, der NDEF-Inhalt. Leere Tags lassen sich aus der Detailansicht
  beschreiben.
- Vier Betriebsarten: **einzeln** (Treffer öffnen), **sammeln** (Liste aufbauen
  und gemeinsam buchen), **Dauerscan** (jeder Treffer wird sofort als gesehen
  gebucht) und **Entnehmen** (scannen, Menge bestätigen, nächstes Teil).
  Taschenlampe und manuelle Eingabe als Rückfallebene.
- **Schnellzugriff**: lange auf das App-Symbol drücken – *Scannen*,
  *Entnehmen*, *Neuer Artikel*.
- Ein unbekannter Code führt direkt ins Formular – mit der Kennung schon drin.
- **Handelsnummern werden geprüft, ohne Netz:** Prüfziffer nach GS1 sowie Art
  und Herkunft der Nummer (EAN-13, UPC-A, Buch, Pfandmarke, hausinterner
  Nummernkreis). Tippfehler fallen damit sofort auf.
- Auf Wunsch schlägt der Server zu einer Handelsnummer den **Produktnamen**
  nach und bietet ihn beim Anlegen an (*Einstellungen → Produktdaten
  nachschlagen*, standardmäßig aus). Gefragt wird der Server, nicht der
  Anbieter – so bleibt ein Zugangsschlüssel dort, und jede Nummer geht
  höchstens einmal nach draußen.

### Detailansicht
Oben die Menge mit Entnehmen und Zugang, darunter „Zuletzt: Entnommen von Anna ·
vor 5 Minuten". Status und Standort in einem Schritt wechseln, QR-Code des
Artikels, die Standort-Historie und das vollständige Änderungsprotokoll mit
Namen. Aus dem Menü: bearbeiten, **als Vorlage kopieren** (alles außer Kennung
und Foto), **Etikett** und **Leihbeleg** als PDF, NFC-Tag beschreiben, mit
Server eine **Ausleihe anfragen**, löschen.

Das Formular ist gegliedert in Grunddaten, Menge und Ort; Status, Ausleihe und
Scan-Warnung sind zugeklappt, oben steht, was eingestellt ist.

### Kategorien
Frei pflegbar, mit eigener Reihenfolge; ein neues Team startet mit acht
Vorgaben. Hängt die App an einem Server, ändern nur **Admins und Lageristen**
die Liste – und zwar dort, damit alle Geräte dieselbe haben.

### Sicherung
- **JSON-Export** über den System-Dateidialog: vollständiger Bestand samt
  Kategorien und Protokoll, wieder einlesbar (ergänzend oder ersetzend).
- **CSV-Export** für die Tabellenkalkulation.
- Bilder bleiben außen vor: ohne Server liegen sie auf dem Gerät, mit Server auf
  ebendiesem.

### Mit Server: Team, Rollen, Abgleich
Unter *Einstellungen → Server* trägst du die Adresse ein, meldest dich an und
legst ein Team an oder trittst per Einladungscode einem bei.

| Rolle | Darf |
|---|---|
| `admin` | alles, dazu Mitglieder und Rollen verwalten |
| `lagerist` | Bestand und Kategorien pflegen, Anfragen entscheiden |
| `mitglied` | lesen und Ausleihen anfragen |

- **Abgleich von selbst:** beim Öffnen der App, alle 30 Sekunden, solange sie
  offen ist, sobald ein Netz dazukommt – WLAN oder VPN – und stündlich im
  Hintergrund; dazu jederzeit per Ziehen in der Bestandsliste. Eigene Änderungen
  gehen hoch, fremde kommen herunter, das Protokoll eingeschlossen.
- Die **Wolke oben** zeigt, wie es steht: Haken – alles abgeglichen; Pfeil –
  Änderungen warten; durchgestrichen – Server gerade nicht erreichbar. Ein Tipp
  darauf zeigt Einzelheiten und gleicht sofort ab.
- Der Reiter **Anfragen** erscheint nur im Team und trägt die Zahl der offenen.
  Löschungen kommen als Merkmal mit.
- **Zusammenführen statt Überschreiben.** Haben zwei Geräte denselben Artikel
  geändert, bleibt beides: Mengen werden verrechnet (von 10 nimmt das eine 2,
  das andere 1 – danach sind es überall 7), verschiedene Felder bleiben beide
  erhalten, nur beim selben Feld gewinnt die spätere Änderung.
- **Ohne Netz geht die Arbeit weiter.** Was offline angelegt oder geändert wird,
  merkt sich die App und überträgt es selbst, sobald der Server wieder
  erreichbar ist – auch wenn die App inzwischen geschlossen wurde. In den
  Servereinstellungen steht, wie viel noch wartet.
- **Artikelbilder** liegen auf dem Server. Die App verkleinert eine Aufnahme,
  lädt sie beim Abgleich hoch und hält auf dem Gerät nur einen
  Zwischenspeicher.
- **Anfragen**: Mitglieder fragen eine Ausleihe an, Lageristen entscheiden; eine
  Zusage setzt den Artikel auf verliehen.
- **Mitglieder**: Admins sehen alle Konten des Teams, ändern Rollen und
  entfernen Konten. Wer selbst gehen will, verlässt das Team an derselben Stelle.

### Oberfläche im Browser

`http://<server-ip>:8080/` zeigt dieselben Daten wie die App: Bestand mit Suche
und Filtern, Artikel anlegen und bearbeiten, Bilder, Behälter samt Inhalt,
Kategorien, Mitglieder, Anfragen und der Bereich *System* mit Version und
bereitliegenden App-Fassungen. Unter der Anmeldemaske steht außerdem der
Knopf, mit dem ein frisches Gerät die App lädt – dafür braucht es kein Konto.
Gescannt wird weiterhin mit der App – Kennungen lassen sich im Browser von Hand
eintragen. Das **erste angelegte Konto betreut den Server** und sieht alle Lager.

Einrichtung des Servers: [`server/README.md`](server/README.md), Schritt für
Schritt für Unraid: [`server/INSTALL-UNRAID.md`](server/INSTALL-UNRAID.md).

## Aktualisieren

Ausführlich in [UPDATE.md](UPDATE.md). Kurz:

- **Server:** Am einfachsten in der Oberfläche unter *System* – ein Knopf
  sichert die Datenbank, lädt die neue Fassung und startet neu; startet sie
  nicht, nimmt der Server wieder die vorherige. Sonst `sh server/update.sh`
  auf dem Host – holt den neuen Stand, sichert
  Datenbank und Bilder, baut das Abbild und startet den Container neu; erst wenn
  der Bau durchläuft, wird gewechselt. Eine bestehende Datenbank läuft weiter,
  fehlende Spalten ergänzt der Server beim Start selbst.
- **App:** Der Server hält die aktuelle **und** die vorherige Fassung bereit und
  holt sich neue Veröffentlichungen selbst (Lesezugriff aufs Projekt nötig). Auf
  dem Handy meldet sich *Einstellungen → Version* mit dem Änderungshinweis,
  sichert den Bestand und installiert nach Zustimmung. Der Rückweg auf die
  vorherige Fassung ist beschrieben – Android verlangt dafür ein
  Deinstallieren, deshalb landet die Datei im Download-Ordner.
- **Beide merken selbst, wenn es etwas Neues gibt.** Aktualisiert wird nie
  ungefragt.

### Versionen

`versionCode`/`versionName` stehen in `app/build.gradle`, die Serverversion in
`server/build.gradle`. Beim Ausliefern wird die Nummer hochgezählt – sonst sehen
die Geräte kein Update. Zu jeder Version gehört eine Datei unter
[`changelog/`](changelog/): je ein Ordner für App und Server, darin ein
Unterordner pro Jahr. `sh changelog/neu.sh app 2.1` legt sie an. Der Text landet
in der Veröffentlichung auf GitHub und im Aktualisierungsdialog auf dem Handy.

## Bauen

Gebaut wird auf GitHub Actions, ohne lokale Android-Installation – getrennt
nach App (`.github/workflows/android.yml`) und Server
(`.github/workflows/server.yml`), und jeweils nur, wenn sich an dem Teil etwas
geändert hat. Eine Änderung an der Doku baut gar nichts.

Der App-Lauf testet, prüft mit Lint, baut die mit R8 verkleinerte Release-APK
und **veröffentlicht sie** unter einer Marke je Versionsnummer
(`app-v2.2.2+10`), zusammen mit einer `app.json` samt Änderungshinweis. Aus
dieser Veröffentlichung bedient sich der Server. Der Server-Lauf testet, baut
das Jar, startet das Docker-Abbild einmal zur Probe und veröffentlicht das Jar
(`server-v2.4.2`).

Lokal, mit JDK 17 und Android SDK (API 35):

```bash
./gradlew testDebugUnitTest    # Tests
./gradlew lintDebug            # Lint
./gradlew assembleRelease      # verkleinerte APK, wie sie veröffentlicht wird
./gradlew installDebug         # auf ein angeschlossenes Gerät
```

### Release signieren

Jede Auslieferung muss denselben Schlüssel tragen, sonst lässt Android das
Update nicht zu („App nicht installiert"). Gesucht wird in dieser Reihenfolge:

1. `keystore.properties` im Projektwurzelverzeichnis (nicht versioniert):

   ```properties
   storeFile=/pfad/zum/schluessel.jks
   storePassword=…
   keyAlias=tagstock
   keyPassword=…
   ```

2. die Umgebungsvariablen `TAGSTOCK_KEYSTORE`, `TAGSTOCK_KEYSTORE_PASSWORT`
   (und optional `TAGSTOCK_KEY_ALIAS`, `TAGSTOCK_KEY_PASSWORT`),
3. `app/verteilung.jks` aus dem Repository.

Ein anderer Schlüssel als der bisherige erzwingt einmalig ein Deinstallieren auf
allen Geräten.

## Tests

`app/src/test` läuft mit Robolectric auf der JVM:

- **MigrationTest** legt echte Datenbanken im Format von Version 1 und 2 an,
  führt die Migrationen aus und prüft das Ergebnis: aus dem Lager wird der
  Standort, aus der Ausleih-Historie das Protokoll, der erste Code wird zur
  Kennung. Room prüft dabei, ob das Schema exakt zu den Entities passt.
- **ArtikelLogikTest** rechnet Warnungen, Überfälligkeit, Suche, Filter,
  Sortierung und Mindestbestand nach.
- **OrtsbaumTest** baut den Baum der Orte – samt Behältern im Kreis.
- **BehaelterortTest** prüft, dass Inhalt dort steht, wo seine Box steht – beim
  Speichern, Einräumen, Umziehen und für alten Bestand.
- **SicherungTest** prüft JSON im Rundlauf und die CSV-Ausgabe samt Maskierung.
- **GtinTest** rechnet Prüfziffern nach und ordnet Präfixe zu.
- **PackungenTest** rechnet Mengen, Verpackungseinheiten und Entnahmen nach.
- **BehaelterketteTest** prüft, dass kein Behälter in sich selbst landet.
- **AbgleichTest** gleicht gegen einen kleinen Probeserver ab: Löschungen
  kommen an, und was während der Übertragung geändert wird, geht nicht
  verloren.
- **BildschirmfotoTest** zeichnet die wichtigsten Bildschirme mit Beispieldaten
  als PNG – nur auf Wunsch: Steht `[bilder]` in der Commit-Nachricht, legt die
  CI sie in der Vorabveröffentlichung `bildschirmfotos` ab.

Der Server hat eigene Tests unter `server/src/test`, die ihn hochfahren und die
Schnittstelle durchgehen (`cd server && ./gradlew test`).

## Datenmodell

Room, aktuell Version 5; die Migrationen ab Version 1 sind hinterlegt, damit ein
Update den Bestand nicht verliert.

```
artikel    (id, serverId, teamId, rfidUid UNIQUE, name, beschreibung, kategorie,
            standort, lagerort, fotoPfad, bildUrl, status, verliehenAn,
            rueckgabeDatum, zuletztGescannt, scanWarnung, menge, istVerpackung,
            packungsGroesse, angebrochen, istBehaelter, behaelterArt,
            behaelterKennung, erstelltAm, geaendertAm, offen)
kategorien (id, serverId, teamId, name UNIQUE, reihenfolge)
protokoll  (id, serverId, artikelId, artikelName, aktion, alterWert, neuerWert,
            nutzer, zeitpunkt, offen)
```

`serverId` verbindet einen Datensatz mit dem Server, `offen` merkt sich, was noch
hochgeladen werden muss. Ohne Server bleiben beide leer.

## Projektstruktur

```
app/src/main/java/de/tagstock/
├── data/       Entities, DAOs, Migrationen, Repository, Abgleich
├── ui/         Activities, Fragmente, Adapter, ViewModel
└── util/       Scanner, NFC, Bilder, PDF, Sicherung, Serverzugriff, GTIN
server/         Eigenständige Serveranwendung (Spring Boot, SQLite, Docker)
changelog/      Was sich geändert hat, je Teil und Jahr
bilder/         Logo in voller Auflösung
UPDATE.md       Aktualisieren, Zurückgehen, Sicherungen
```

## Berechtigungen

- `CAMERA` – wird erst beim ersten Scan abgefragt; ohne Freigabe bleibt der
  NFC-Scan nutzbar.
- `NFC` – Geräte ohne NFC-Chip können die App trotzdem installieren.
- `INTERNET` – nur für den Serverzugriff; ohne eingerichteten Server ruft die App
  nichts auf. Unverschlüsselte Verbindungen sind ausdrücklich erlaubt, weil der
  Server im eigenen Netz HTTP spricht (`res/xml/netzwerk.xml`).
- `REQUEST_INSTALL_PACKAGES` – nur, um eine vom eigenen Server geladene
  Aktualisierung an den Systemdialog zu übergeben. Installiert wird sie erst
  nach Zustimmung dort.
- Für Sicherung und Bilder werden keine Speicherberechtigungen gebraucht: Dateien
  laufen über den System-Dateidialog, Aufnahmen liegen im privaten
  App-Verzeichnis.
