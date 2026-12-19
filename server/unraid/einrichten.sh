#!/bin/bash
# TagStock-Server als richtigen Unraid-Container einrichten - mit Bearbeiten,
# Projektseite, Hilfe und Update-Anzeige im Docker-Reiter, wie jeder andere.
#
#   bash einrichten.sh
#
# Was passiert:
#   1. Einstellungen des bisherigen Containers lesen (Port, Datenordner,
#      Variablen wie Admin-Passwort und Token) - nichts geht verloren.
#   2. Das fertige Abbild von ghcr.io holen. Klappt das nicht, bleibt alles,
#      wie es ist.
#   3. Die Unraid-Vorlage schreiben - mit genau diesen Einstellungen.
#   4. Die Datenbank sichern, den alten Container ersetzen. Die Daten liegen
#      im Ordner auf dem Array und bleiben unberuehrt.
#   5. Das alte, selbst gebaute Abbild wegraeumen - nichts bleibt verwaist.
#
# Danach aktualisiert Unraid den Server selbst: Docker-Reiter, "Nach
# Aktualisierungen suchen", "Aktualisieren".
set -e

NAME=${TAGSTOCK_CONTAINER:-tagstock-server}
ABBILD=${TAGSTOCK_ABBILD:-ghcr.io/hunterfast/tagstock-server:latest}
VORLAGEN=${TAGSTOCK_VORLAGEN:-/boot/config/plugins/dockerMan/templates-user}
AUTOSTART=${TAGSTOCK_AUTOSTART:-/var/lib/docker/unraid-autostart}
ZWEIG=claude/android-lager-app-barcode-nfc-qe3kev
ROH=https://raw.githubusercontent.com/hunterfast/TagStock/$ZWEIG
ICON="$ROH/server/icon.png"
WEBUI='http://[IP]:[PORT:8080]/'
VORLAGE="$VORLAGEN/my-$NAME.xml"

if [ ! -d "$(dirname "$VORLAGEN")" ]; then
    echo "Hier fehlt $(dirname "$VORLAGEN") - das sieht nicht nach Unraid aus." >&2
    echo "Auf anderen Hosts: docker compose (server/docker-compose.yml)." >&2
    exit 1
fi

# ----------------------------------------------------------- 1. Einstellungen
PORT=8080
DATEN=/mnt/user/appdata/tagstock
NETZ=bridge
ZEITZONE=Europe/Berlin
declare -a VARIABLEN=()
ALT_ABBILD=""

if docker inspect "$NAME" >/dev/null 2>&1; then
    echo "== Einstellungen von $NAME uebernehmen"
    WERT=$(docker inspect "$NAME" --format \
        '{{range $p, $b := .HostConfig.PortBindings}}{{if eq $p "8080/tcp"}}{{range $b}}{{.HostPort}}{{end}}{{end}}{{end}}')
    [ -n "$WERT" ] && PORT=$WERT
    WERT=$(docker inspect "$NAME" --format \
        '{{range .Mounts}}{{if eq .Destination "/data"}}{{.Source}}{{end}}{{end}}')
    [ -n "$WERT" ] && DATEN=$WERT
    WERT=$(docker inspect "$NAME" --format '{{.HostConfig.NetworkMode}}')
    case "$WERT" in ''|default) ;; *) NETZ=$WERT ;; esac
    ALT_ABBILD=$(docker inspect "$NAME" --format '{{.Image}}')
    while IFS= read -r ZEILE; do
        SCHLUESSEL=${ZEILE%%=*}
        INHALT=${ZEILE#*=}
        case "$SCHLUESSEL" in
            TZ) [ -n "$INHALT" ] && ZEITZONE=$INHALT ;;
            # Diese setzt das Abbild selbst.
            TAGSTOCK_DB|TAGSTOCK_PORT|TAGSTOCK_SERVER_ORDNER) ;;
            TAGSTOCK_*) [ -n "$INHALT" ] && VARIABLEN+=("$SCHLUESSEL=$INHALT") ;;
        esac
    done < <(docker inspect "$NAME" --format '{{range .Config.Env}}{{println .}}{{end}}')
    echo "   Port $PORT, Daten $DATEN, Netz $NETZ, ${#VARIABLEN[@]} TagStock-Variablen"
else
    echo "== Kein Container $NAME vorhanden - es wird ein neuer angelegt"
fi

wert() {
    local SUCHE=$1 EINTRAG
    for EINTRAG in "${VARIABLEN[@]}"; do
        if [ "${EINTRAG%%=*}" = "$SUCHE" ]; then
            printf '%s' "${EINTRAG#*=}"
            return
        fi
    done
}

# Fuer die XML-Datei: & < > " ' maskieren.
xml() {
    printf '%s' "$1" | sed -e 's/&/\&amp;/g' -e 's/</\&lt;/g' -e 's/>/\&gt;/g' \
        -e 's/"/\&quot;/g' -e "s/'/\&apos;/g"
}

# ------------------------------------------------------------------ 2. Abbild
echo "== Abbild holen: $ABBILD"
if ! docker pull "$ABBILD"; then
    echo "   Das Abbild liess sich nicht holen - es wurde nichts veraendert." >&2
    echo "   Ist der Server online? Ist das Paket auf GitHub oeffentlich?" >&2
    exit 1
fi

# ----------------------------------------------------------------- 3. Vorlage
echo "== Vorlage schreiben: $VORLAGE"
mkdir -p "$VORLAGEN"
[ -f "$VORLAGE" ] && cp "$VORLAGE" "$VORLAGE.bak"
{
    cat <<KOPF
<?xml version="1.0"?>
<Container version="2">
  <Name>$(xml "$NAME")</Name>
  <Repository>$(xml "$ABBILD")</Repository>
  <Registry>https://github.com/hunterfast/TagStock/pkgs/container/tagstock-server</Registry>
  <Network>$(xml "$NETZ")</Network>
  <MyIP/>
  <Shell>bash</Shell>
  <Privileged>false</Privileged>
  <Support>https://github.com/hunterfast/TagStock/blob/$ZWEIG/server/INSTALL-UNRAID.md</Support>
  <Project>https://github.com/hunterfast/TagStock</Project>
  <ReadMe>https://github.com/hunterfast/TagStock/blob/$ZWEIG/server/README.md</ReadMe>
  <Overview>Server fuer die TagStock-App: Bestand mit Barcode, QR und NFC, Teams mit Rollen, Leih-Anfragen und Abgleich zwischen mehreren Handys. Mit Weboberflaeche zum Verwalten und Aktualisieren.</Overview>
  <Category>Tools: Productivity:</Category>
  <WebUI>$WEBUI</WebUI>
  <TemplateURL>$ROH/server/unraid/my-tagstock-server.xml</TemplateURL>
  <Icon>$ICON</Icon>
  <ExtraParams>--restart=unless-stopped</ExtraParams>
  <PostArgs/>
  <CPUset/>
  <DateInstalled>$(date +%s)</DateInstalled>
  <DonateText/>
  <DonateLink/>
  <Requires/>
  <Config Name="Web-Port" Target="8080" Default="8080" Mode="tcp" Description="Oberflaeche im Browser und Schnittstelle fuer die App" Type="Port" Display="always" Required="true" Mask="false">$(xml "$PORT")</Config>
  <Config Name="Daten" Target="/data" Default="/mnt/user/appdata/tagstock" Mode="rw" Description="Datenbank, Bilder, App-Fassungen und Sicherungen" Type="Path" Display="always" Required="true" Mask="false">$(xml "$DATEN")</Config>
  <Config Name="Admin-Passwort" Target="TAGSTOCK_ADMIN_PASSWORT" Default="" Mode="" Description="Wer es kennt, wird Admin des Servers - beim Registrieren oder unter System. Leer: kein solcher Weg." Type="Variable" Display="always" Required="false" Mask="true">$(xml "$(wert TAGSTOCK_ADMIN_PASSWORT)")</Config>
  <Config Name="Registrierungscode" Target="TAGSTOCK_REGISTRIERUNGSCODE" Default="" Mode="" Description="Wenn gesetzt, braucht jede Registrierung nach der ersten diesen Code" Type="Variable" Display="always" Required="false" Mask="false">$(xml "$(wert TAGSTOCK_REGISTRIERUNGSCODE)")</Config>
  <Config Name="GitHub-Token" Target="TAGSTOCK_GITHUB_TOKEN" Default="" Mode="" Description="Freiwillig: Lesezugriff, damit der Server App und eigene Updates selbst holt" Type="Variable" Display="advanced" Required="false" Mask="true">$(xml "$(wert TAGSTOCK_GITHUB_TOKEN)")</Config>
KOPF
    # Alles Weitere, was am alten Container gesetzt war, kommt mit.
    for EINTRAG in "${VARIABLEN[@]}"; do
        SCHLUESSEL=${EINTRAG%%=*}
        case "$SCHLUESSEL" in
            TAGSTOCK_ADMIN_PASSWORT|TAGSTOCK_REGISTRIERUNGSCODE|TAGSTOCK_GITHUB_TOKEN) ;;
            *) printf '  <Config Name="%s" Target="%s" Default="" Mode="" Description="" Type="Variable" Display="advanced" Required="false" Mask="false">%s</Config>\n' \
                   "$(xml "$SCHLUESSEL")" "$(xml "$SCHLUESSEL")" "$(xml "${EINTRAG#*=}")" ;;
        esac
    done
    echo '</Container>'
} > "$VORLAGE.neu"
mv "$VORLAGE.neu" "$VORLAGE"
# Die Datei enthaelt womoeglich Passwort und Token - nur fuer root lesbar.
chmod 600 "$VORLAGE" 2>/dev/null || true

# ----------------------------------------------------------------- 4. Wechsel
if [ ! -d "$DATEN" ]; then
    # Neu eingerichtet: Der Container laeuft als 99:100 (nobody:users).
    mkdir -p "$DATEN/bilder"
    chown -R 99:100 "$DATEN"
fi
if [ -f "$DATEN/tagstock.db" ]; then
    mkdir -p "$DATEN/sicherungen"
    SICHERUNG="$DATEN/sicherungen/tagstock-vor-unraid-vorlage-$(date +%Y-%m-%d-%H%M).db"
    cp "$DATEN/tagstock.db" "$SICHERUNG"
    chown 99:100 "$SICHERUNG" 2>/dev/null || true
    echo "== Datenbank gesichert: $SICHERUNG"
fi

if docker inspect "$NAME" >/dev/null 2>&1; then
    echo "== Alten Container entfernen (die Daten bleiben in $DATEN)"
    docker rm -f "$NAME" >/dev/null
fi

echo "== Container anlegen - so, wie Unraid es aus der Vorlage tut"
declare -a UMGEBUNG=(-e "TZ=$ZEITZONE" -e "HOST_OS=Unraid" -e "HOST_HOSTNAME=$(hostname)"
    -e "HOST_CONTAINERNAME=$NAME")
for EINTRAG in "${VARIABLEN[@]}"; do
    UMGEBUNG+=(-e "$EINTRAG")
done
docker run -d --name="$NAME" --net="$NETZ" "${UMGEBUNG[@]}" \
    -l net.unraid.docker.managed=dockerman \
    -l "net.unraid.docker.webui=$WEBUI" \
    -l "net.unraid.docker.icon=$ICON" \
    -l net.unraid.docker.shell=bash \
    -p "$PORT:8080/tcp" -v "$DATEN:/data:rw" \
    --restart=unless-stopped "$ABBILD" >/dev/null

# Autostart-Schalter im Docker-Reiter auf AN.
if [ -d "$(dirname "$AUTOSTART")" ] && ! grep -qs "^$NAME\b" "$AUTOSTART"; then
    echo "$NAME" >> "$AUTOSTART"
fi

# --------------------------------------------------------------- 5. Aufraeumen
echo "== Alte Abbilder wegraeumen"
NEU_ABBILD=$(docker image inspect -f '{{.Id}}' "$ABBILD" 2>/dev/null || true)
if [ -n "$ALT_ABBILD" ] && [ "$ALT_ABBILD" != "$NEU_ABBILD" ]; then
    docker image rm "$ALT_ABBILD" >/dev/null 2>&1 \
        && echo "   altes Abbild entfernt" \
        || echo "   altes Abbild wird noch benutzt - bleibt"
fi
# Das lokal gebaute "tagstock-server" braucht niemand mehr.
docker image rm tagstock-server:latest >/dev/null 2>&1 || true
for ETIKETT in "de.tagstock.abbild" "org.opencontainers.image.title=TagStock-Server"; do
    docker image prune -f --filter "label=$ETIKETT" >/dev/null 2>&1 || true
done

# ------------------------------------------------------------------ Kontrolle
echo "== Warten, bis der Server antwortet"
for i in $(seq 1 45); do
    ANTWORT=$(wget -q -O- "http://127.0.0.1:$PORT/api/v1/status" 2>/dev/null || true)
    if [ -n "$ANTWORT" ]; then
        echo "   $ANTWORT"
        echo
        echo "Fertig. Im Docker-Reiter die Seite neu laden: $NAME hat jetzt"
        echo "Bearbeiten, Projektseite und Hilfe. Updates kommen ueber"
        echo "\"Nach Aktualisierungen suchen\" und \"Aktualisieren\"."
        exit 0
    fi
    sleep 2
done
echo "   Der Server antwortet noch nicht. Log ansehen:" >&2
echo "   docker logs $NAME --tail 80" >&2
exit 1
