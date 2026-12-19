# TagStock-Server auf Unraid einrichten

Schritt-für-Schritt-Anleitung vom leeren Unraid-Server bis zur App, die sich
verbindet. Rechne mit 20–30 Minuten, davon 10 Minuten Bauzeit für das Abbild.

Ersetze in allen Befehlen `<server-ip>` durch die IP deines Unraid-Servers
(steht in der Weboberfläche oben rechts unter *Settings → Network Settings*,
z. B. `192.168.1.50`).

---

## Der einfache Weg: fertiges Abbild mit Unraid-Vorlage (empfohlen)

Seit Server 2.8.0 liegt das fertige Abbild unter
`ghcr.io/hunterfast/tagstock-server` – wie bei binhex, Home Assistant & Co.
Unraid legt den Container dann aus einer **Vorlage** an. Im Docker-Reiter hat
er damit alles, was die anderen auch haben: **Bearbeiten**, **Projektseite**,
**Hilfe**, den **Autostart-Schalter** und die Anzeige *„Auf dem neusten
Stand“* bzw. *„Aktualisierung verfügbar“*. Gebaut wird nichts mehr, und es
bleiben keine verwaisten Abbilder liegen.

**Ein Befehl im Unraid-Terminal** (`>_` oben rechts) – für eine neue
Einrichtung genauso wie zum **Umstellen eines bestehenden Containers**:

```bash
wget -O /tmp/tagstock-einrichten.sh https://raw.githubusercontent.com/hunterfast/TagStock/claude/android-lager-app-barcode-nfc-qe3kev/server/unraid/einrichten.sh
bash /tmp/tagstock-einrichten.sh
```

Das Skript übernimmt Port, Datenordner und alle Variablen (Admin-Passwort,
Token, Registrierungscode …) des bisherigen Containers, holt das Abbild,
schreibt die Vorlage nach
`/boot/config/plugins/dockerMan/templates-user/my-tagstock-server.xml`, sichert
die Datenbank, ersetzt den Container und räumt das alte, selbst gebaute Abbild
weg. Die Daten in `/mnt/user/appdata/tagstock` bleiben unberührt. Danach im
Docker-Reiter die Seite neu laden.

**Lieber von Hand?**

1. Vorlage holen:
   ```bash
   wget -O /boot/config/plugins/dockerMan/templates-user/my-tagstock-server.xml \
     https://raw.githubusercontent.com/hunterfast/TagStock/claude/android-lager-app-barcode-nfc-qe3kev/server/unraid/my-tagstock-server.xml
   ```
2. Einen vorhandenen Container `tagstock-server` entfernen (Docker-Reiter →
   Symbol anklicken → *Entfernen*; die Daten bleiben im Ordner).
3. *Docker* → **Container hinzufügen** → oben bei *Vorlage* unter
   „Benutzervorlagen“ **tagstock-server** wählen.
4. **Admin-Passwort** eintragen (das Feld ist verdeckt), bei Bedarf unter
   *Erweiterte Ansicht* das GitHub-Token → **Anwenden**.

**Aktualisieren** geht dann wie bei jedem anderen Container: *Docker* →
**Nach Aktualisierungen suchen** → beim TagStock-Server **Aktualisieren**.
Unraid holt das neue Abbild, legt den Container mit denselben Einstellungen
neu an und entfernt das alte Abbild. Einstellungen ändern: Symbol anklicken →
**Bearbeiten**.

Die Schritte 1 bis 4 weiter unten (selbst bauen) brauchst du auf diesem Weg
nicht; ab Schritt 5 gilt alles genauso.

---

## 0. Voraussetzungen

| Was | Prüfen |
|---|---|
| Unraid 6.10 oder neuer | *Tools → Update OS* |
| Docker läuft | *Settings → Docker* → „Enable Docker" steht auf **Yes** |
| Array gestartet | Startseite → *Main* → Array ist **Started** |
| Share `appdata` vorhanden | *Shares* → `appdata` ist gelistet |
| Etwa 1 GB freier Platz | für Abbild, Datenbank und Bilder |

Die Anleitung nutzt zweimal das Unraid-Terminal: Weboberfläche oben rechts auf
das **`>_`**-Symbol klicken. Alternativ per SSH auf den Server.

---

## 1. Quellcode auf den Server holen

Im Unraid-Terminal:

```bash
mkdir -p /mnt/user/appdata/tagstock-quelle
cd /mnt/user/appdata/tagstock-quelle
git clone https://github.com/hunterfast/TagStock.git .
```

Meldet Unraid `git: command not found`, installiere zuerst über *Apps* (Community
Applications) das Plugin **„NerdTools"** und aktiviere darin `git`. Ohne git geht
es auch ohne Plugin:

```bash
mkdir -p /mnt/user/appdata/tagstock-quelle
cd /mnt/user/appdata/tagstock-quelle
wget -O quelle.zip https://github.com/hunterfast/TagStock/archive/refs/heads/main.zip
unzip quelle.zip && mv TagStock-main/* . && rm -rf TagStock-main quelle.zip
```

Prüfen, dass der Serverordner da ist:

```bash
ls /mnt/user/appdata/tagstock-quelle/server
# build.gradle  docker-compose.yml  Dockerfile  gradle  gradlew  README.md  src
```

---

## 2. Abbild bauen

Das Abbild baut sich selbst – auf dem Server muss kein Java installiert sein.

```bash
docker build -t tagstock-server /mnt/user/appdata/tagstock-quelle/server
```

Der erste Durchlauf lädt Java und die Bibliotheken und dauert je nach Anbindung
5–15 Minuten. Am Ende steht `Successfully tagged tagstock-server:latest`.

Kontrolle:

```bash
docker images | grep tagstock-server
```

---

## 3. Ordner für Daten anlegen

Hier landen Datenbank und Bilder. `99:100` ist auf Unraid `nobody:users` – genau
die Kennung, unter der der Container läuft.

```bash
mkdir -p /mnt/user/appdata/tagstock/bilder
chown -R 99:100 /mnt/user/appdata/tagstock
```

---

## 4. Container starten

Es gibt zwei Wege. **Weg A** ist bequemer, wenn du das Compose-Plugin hast,
**Weg B** braucht kein Plugin und zeigt den Container in der gewohnten
Docker-Ansicht von Unraid.

### Weg A: Docker Compose Manager

1. *Apps* → nach **„Docker Compose Manager"** suchen → installieren.
2. *Docker* → unten **„Add New Stack"** → Name `tagstock` → anlegen.
3. Beim neuen Stack auf das Zahnrad → **„Edit Stack" → „Edit Compose File"**.
4. Den Inhalt von `/mnt/user/appdata/tagstock-quelle/server/docker-compose.yml`
   hineinkopieren und dabei die erste Zeile des Dienstes anpassen: statt
   `build: .` schreibst du `image: tagstock-server` (das Abbild hast du in
   Schritt 2 schon gebaut). Speichern.
5. **„Compose Up"** drücken.

Oder ganz ohne Klicks, direkt im Terminal:

```bash
cd /mnt/user/appdata/tagstock-quelle/server
docker compose up -d
```

### Weg B: Über die Unraid-Oberfläche

*Docker* → **Add Container** → oben rechts **„Basic View"** auf **„Advanced
View"** stellen. Dann ausfüllen:

| Feld | Wert |
|---|---|
| Name | `tagstock-server` |
| Repository | `tagstock-server` |
| Network Type | `bridge` |
| Console shell command | `Shell` |
| Restart Policy | `Unless Stopped` |

Danach viermal **„Add another Path, Port, Variable, Label or Device"**:

**Port**
| Feld | Wert |
|---|---|
| Config Type | `Port` |
| Name | `Web` |
| Container Port | `8080` |
| Host Port | `8080` |
| Connection Type | `TCP` |

**Pfad**
| Feld | Wert |
|---|---|
| Config Type | `Path` |
| Name | `Daten` |
| Container Path | `/data` |
| Host Path | `/mnt/user/appdata/tagstock` |
| Access Mode | `Read/Write` |

**Variable (Registrierungscode)**
| Feld | Wert |
|---|---|
| Config Type | `Variable` |
| Name | `Registrierungscode` |
| Key | `TAGSTOCK_REGISTRIERUNGSCODE` |
| Value | vorerst leer lassen (siehe Schritt 7) |

**Variable (Admin-Passwort)**
| Feld | Wert |
|---|---|
| Config Type | `Variable` |
| Name | `Admin-Passwort` |
| Key | `TAGSTOCK_ADMIN_PASSWORT` |
| Value | dein Admin-Passwort |

Wer dieses Passwort kennt, wird Admin des Servers – siehe Schritt 6b.

**Icon (damit die Kachel dein Logo zeigt)**

Im Feld *Icon URL* einfach `http://<server-ip>:8080/icon.png` eintragen – das
Logo liefert der Server selbst aus. Alternativ die Datei `server/icon.png` aus
dem Quellordner verwenden.

**Variable (Zeitzone)**
| Feld | Wert |
|---|---|
| Config Type | `Variable` |
| Key | `TZ` |
| Value | `Europe/Berlin` |

Unten **Apply** – der Container startet.

---

## 5. Prüfen, ob er läuft

```bash
curl http://<server-ip>:8080/api/v1/status
```

Erwartete Antwort:

```json
{"anwendung":"TagStock-Server","apiVersion":1,"bereit":true,"eingerichtet":false}
```

`"eingerichtet":false` heißt: es gibt noch kein Konto. Das ist an dieser Stelle
richtig so.

Kommt keine Antwort:

```bash
docker ps | grep tagstock          # läuft der Container?
docker logs tagstock-server --tail 50
```

---

## 6. App verbinden und erstes Konto anlegen

Auf dem Handy in der TagStock-App:

1. *Einstellungen* → **Server**.
2. Adresse eintragen: `http://<server-ip>:8080` → **Prüfen**. Die App meldet
   „Server erreichbar".
3. **Registrieren**: E-Mail, Name, Passwort (mindestens 8 Zeichen). Das erste
   Konto darf sich immer anlegen und wird Admin.
4. **Team anlegen**, z. B. „Werkstatt". Die acht Standardkategorien legt der
   Server dabei gleich mit an.
5. Zurück in den Bestand, Liste nach unten ziehen – der erste Abgleich läuft.

Weitere Personen holst du ins Team:

- Du (Admin): *Einstellungen → Server → Einladung erzeugen*, Rolle wählen
  (`lagerist` darf den Bestand pflegen, `mitglied` nur lesen und anfragen).
- Die andere Person: App installieren, Serveradresse eintragen, **registrieren**,
  dann **„Team beitreten"** und den Code eingeben. Der Code gilt sieben Tage.

**Rolle später ändern:** Erzeuge einen neuen Einladungscode mit der gewünschten
Rolle und lass ihn dieselbe Person noch einmal eingeben – das Team bleibt, die
Rolle wird überschrieben. Das letzte Adminkonto lässt sich nicht herabstufen.

Wer darf was:

| Rolle | Bestand ändern | Kategorien anlegen und löschen | Bilder hochladen | Anfragen entscheiden |
|---|---|---|---|---|
| `admin` | ja | ja | ja | ja |
| `lagerist` | ja | ja | ja | ja |
| `mitglied` | nein | nein | nein | nein, darf nur fragen |

---

## 6b. Admin werden mit dem Admin-Passwort

Admin des Servers ist zunächst das erste Konto. Es sieht jedes Lager, darf dort
alles und spielt unter *System* Aktualisierungen ein. Weitere Konten werden
Admin über das Admin-Passwort aus Schritt 4 (`TAGSTOCK_ADMIN_PASSWORT`):

- **Neues Konto:** `http://<server-ip>:8080/` öffnen → **„Noch kein Konto?
  Registrieren“** → Felder ausfüllen und unten das **Admin-Passwort**
  eintragen. Es ersetzt dabei auch den Registrierungscode aus Schritt 7.
- **Bestehendes Konto:** anmelden → Reiter **System** → Karte **„Admin
  werden“** → Passwort eingeben.

Groß- und Kleinschreibung zählen. Nach fünf falschen Versuchen ist die
jeweilige Adresse für 15 Minuten gesperrt. Ist die Variable leer, gibt es
beide Felder nicht.

Die Variable nachträglich setzen: *Docker* → `tagstock-server` → *Edit* →
**„Add another Path, Port, Variable…“** → wie oben → **Apply**.

---

## 7. Registrierung schließen

Solange kein Code gesetzt ist, kann jeder, der den Server erreicht, ein Konto
anlegen. Sobald deine Leute drin sind:

- **Weg A:** in der Compose-Datei `TAGSTOCK_REGISTRIERUNGSCODE: "deinCode"`
  setzen, dann `docker compose up -d`.
- **Weg B:** *Docker* → `tagstock-server` → *Edit* → Variable `Value` füllen →
  **Apply**.

Ab dann braucht jede weitere Registrierung diesen Code. Bereits angelegte Konten
bleiben unberührt.

---

## 7b. Produktdaten nachschlagen (freiwillig)

Beim Scannen eines Hersteller-Barcodes kann der Server den Produktnamen
vorschlagen. Standardmäßig ist das **aus** – der Server fragt dann nichts nach
außen. Zum Einschalten eine Variable ergänzen (Weg A in der Compose-Datei,
Weg B über *Edit* am Container):

| Key | Value |
|---|---|
| `TAGSTOCK_GTIN_DIENST` | `opengtindb` |
| `TAGSTOCK_GTIN_SCHLUESSEL` | Kennung von opengtindb.org, sonst leer |

In der App zusätzlich *Einstellungen → Produktdaten nachschlagen* einschalten.
Jede Nummer geht höchstens einmal nach draußen, danach bedient der Server sie
aus seinem Zwischenspeicher. Bei Werkzeug und Technik sind die Trefferquoten
mäßig; gut abgedeckt sind Lebensmittel und Drogerie.

---

## 8. Sicherung

Alles liegt in einem Ordner:

```
/mnt/user/appdata/tagstock/
├── tagstock.db     Konten, Teams, Bestand, Protokoll
└── bilder/         Artikelbilder, nach Team sortiert
```

Für ein sauberes Backup den Container kurz anhalten:

```bash
docker stop tagstock-server
tar czf /mnt/user/backups/tagstock-$(date +%F).tar.gz -C /mnt/user/appdata tagstock
docker start tagstock-server
```

Zurückspielen: Container stoppen, Ordner ersetzen, Container starten.

Wer das Plugin **„Appdata Backup"** nutzt, hat den Ordner ohnehin dabei.

---

## 9. Auf eine neue Version aktualisieren

> Der vollständige Ablauf – auch für die App und den Weg zurück – steht in
> [../UPDATE.md](../UPDATE.md).

Ein Befehl macht alles: neuen Stand holen, Daten sichern, Abbild bauen,
Container neu starten und prüfen, ob er wieder antwortet.

```bash
sh /mnt/user/appdata/tagstock-quelle/server/update.sh
```

Bricht der Bau ab, bleibt der laufende Container unangetastet – gewechselt wird
erst, wenn das neue Abbild fertig ist. Die Sicherung landet unter
`/mnt/user/appdata/tagstock/sicherungen/`.

**Keine verwaisten Abbilder:** Jeder Neubau nimmt dem alten Abbild den Namen –
Unraid zeigt es dann im Docker-Reiter als *orphan image*. Das Skript räumt
deshalb auf, sobald die neue Fassung antwortet: Es löscht das alte Abbild und
die Zwischenstufe des Baus. Fremde Abbilder rührt es nicht an.

Liegen von früheren Updates noch verwaiste Abbilder herum, entfernt sie
einmalig:

```bash
docker image prune -f
```

Das löscht nur namenlose Abbilder, an denen kein Container hängt – genau das,
was Unraid als *orphan* anzeigt. Ganz ohne neue Abbilder kommt das Update aus
der Oberfläche aus (*System → Aktualisieren*, siehe
[../UPDATE.md](../UPDATE.md)): Dabei lädt der Server nur seine neue Fassung
ins Volume.

Hast du die erste Fassung ohne `git clone` installiert (Archiv im Browser
geladen und entpackt), findet das Skript keinen Git-Ordner. Der Weg zurück auf
die Schiene steht in [../UPDATE.md](../UPDATE.md#wenn-du-die-erste-fassung-von-hand-installiert-hast).

Von Hand geht es genauso – nur muss der Container **neu angelegt** werden, ein
`docker restart` behält das alte Abbild:

```bash
cd /mnt/user/appdata/tagstock-quelle
git pull
docker build -t tagstock-server server
# Weg B: im Docker-Reiter den Container anklicken, Edit, unten Apply
# Weg A: cd server && docker compose up -d --build
# danach das alte, jetzt namenlose Abbild wegräumen:
docker image prune -f --filter label=org.opencontainers.image.title=TagStock-Server
docker image prune -f --filter label=de.tagstock.abbild
```

Die Daten liegen im Volume und überstehen das. Neue Tabellen legt der Server
beim Start an, **neue Spalten in bestehenden Tabellen ergänzt er ebenfalls
selbst** – eine Datenbank aus einer älteren Fassung läuft also einfach weiter.

**Woher weißt du, dass es etwas Neues gibt?** Der Server vergleicht seine
Version mit der neuesten Serverfassung unter den Veröffentlichungen – aber nur,
wenn jemand nachfragt, und höchstens einmal pro Woche. In der App steht das
unter *Einstellungen → Version*; direkt abfragen kannst du es so:

```bash
curl http://<server-ip>:8080/api/v1/status        # Version und Bauzeitpunkt
```

Soll der Server nur noch auf Knopfdruck nach draußen schauen, setze
`TAGSTOCK_UPDATE_PRUEFEN` auf `false`.

---

## 9b. Die App über den Server verteilen

Damit die Handys nicht einzeln bei GitHub laden müssen, hält der Server die App
bereit – die aktuelle **und** die vorherige Fassung, damit ein Gerät zurück kann,
wenn mit der neuen etwas nicht stimmt.

### Selbst holen lassen (empfohlen)

Weil das Projekt nicht öffentlich ist, braucht der Server einen Lesezugriff:
ein fein abgestuftes Token, nur für dieses Projekt, nur **Contents: Read-only**.
Jeden Klick dazu – erzeugen, eintragen, prüfen, austauschen – beschreibt
[../UPDATE.md → Zugangsschlüssel anlegen](../UPDATE.md#zugangsschlüssel-anlegen).

Kurz: Token erzeugen, am Container als Variable eintragen:

| Key | Value |
|---|---|
| `TAGSTOCK_GITHUB_TOKEN` | `github_pat_…` |

Danach sieht der Server nach, sobald die App das erste Mal fragt – und dann
höchstens einmal pro Woche, nie von sich aus. Ist dort eine höhere
`versionCode` als die, die er hat, lädt er die Datei – sonst rührt er sich
nicht. Vor jedem Wechsel legt er eine Sicherung der Datenbank unter
`/mnt/user/appdata/tagstock/sicherungen/` an; die letzten zehn bleiben liegen.

Sofort nachsehen lassen (statt auf die nächste Woche zu warten) geht aus der
App heraus über *Einstellungen → Nach Aktualisierungen sehen*.

### Von Hand ablegen

Geht genauso, etwa ohne Token:

```
/mnt/user/appdata/tagstock/app/aktuell/tagstock.apk
/mnt/user/appdata/tagstock/app/aktuell/app.json
/mnt/user/appdata/tagstock/app/vorher/tagstock.apk     (freiwillig)
/mnt/user/appdata/tagstock/app/vorher/app.json
```

Die `app.json` sieht so aus:

```json
{"versionCode": 2, "versionName": "2.0", "hinweis": "Was sich geändert hat …"}
```

Danach `chown -R 99:100 /mnt/user/appdata/tagstock/app` nicht vergessen.

### Auf dem Handy

Unter *Einstellungen → Version* steht, welche Fassung läuft und ob eine neuere
bereitliegt. Ein Tipp darauf zeigt den Änderungshinweis; nach dem Bestätigen
legt die App eine Sicherung des Bestands an, lädt die Datei vom Server und
übergibt sie dem System – installiert wird erst nach dem Systemdialog.

**Zurück auf die vorherige Fassung:** Android installiert keine ältere Fassung
über eine neuere. Die App lädt sie deshalb in den Download-Ordner, wo sie das
Deinstallieren übersteht; danach TagStock deinstallieren, die Datei im
Dateimanager öffnen und wieder am Server anmelden – der Bestand kommt vom
Server zurück.

---

## 10. Zugriff von unterwegs

Der Container spricht **HTTP ohne Verschlüsselung**. Im eigenen WLAN ist das in
Ordnung. Sobald du von außen zugreifen willst, nimm einen der beiden Wege – aber
**öffne niemals einfach Port 8080 im Router**:

- **Tailscale oder WireGuard** (in Unraid eingebaut: *Settings → VPN Manager*).
  Das Handy ist dann im Heimnetz, die Adresse bleibt `http://<server-ip>:8080`.
  Das ist der einfachste und sicherste Weg.
- **Reverse Proxy mit TLS**, etwa *Nginx Proxy Manager* oder *SWAG* aus den Apps.
  Dort eine Domain auf `http://<server-ip>:8080` zeigen lassen und ein
  Let's-Encrypt-Zertifikat holen. In der App trägst du dann
  `https://tagstock.deine-domain.de` ein. Setze in diesem Fall unbedingt den
  Registrierungscode aus Schritt 7.

---

## 11. Wenn etwas klemmt

| Symptom | Ursache und Lösung |
|---|---|
| `docker build` bricht mit Netzwerkfehler ab | Der Bau lädt Java-Bibliotheken. Nochmal starten; bei Proxy-Umgebungen `docker build --network host …` |
| Container startet und stoppt sofort | `docker logs tagstock-server --tail 80` ansehen. Meist Rechte: `chown -R 99:100 /mnt/user/appdata/tagstock` |
| `Port is already allocated` | Ein anderer Container hat 8080. Im Container-Formular den Host-Port auf z. B. `8081` ändern; in der App dann `http://<server-ip>:8081` |
| App meldet „Server nicht erreichbar" | IP und Port prüfen, `http://` nicht vergessen, Handy im selben Netz? `curl` vom Server aus testen (Schritt 5) |
| App meldet „Anmeldung erforderlich" | Der Token ist abgelaufen (Standard 180 Tage). In *Einstellungen → Server* neu anmelden |
| Bilder erscheinen nicht auf dem zweiten Gerät | Erst nach einem Abgleich: Bestandsliste nach unten ziehen. Prüfen, ob `/mnt/user/appdata/tagstock/bilder` gefüllt ist |
| „Nur Lageristen und Admins dürfen den Bestand ändern" | Die Rolle im Team ist `mitglied`. Ein Admin erzeugt einen neuen Einladungscode mit der Rolle `lagerist`; wer ihn eingibt, bekommt die neue Rolle (siehe unten) |
| Alles auf Anfang | Container stoppen, `/mnt/user/appdata/tagstock` löschen, Container starten. **Damit sind alle Konten und der ganze Bestand weg.** |

Laufende Ausgabe mitlesen:

```bash
docker logs -f tagstock-server
```
