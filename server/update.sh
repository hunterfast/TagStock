#!/bin/sh
# TagStock-Server aktualisieren: sichern, neu bauen, neu starten.
#
#   sh /mnt/user/appdata/tagstock-quelle/server/update.sh
#
# Bricht bei jedem Fehler ab, ohne den laufenden Container anzuruehren - erst
# wenn das neue Abbild fertig gebaut ist, wird gewechselt.
set -e

QUELLE=${TAGSTOCK_QUELLE:-/mnt/user/appdata/tagstock-quelle}
DATEN=${TAGSTOCK_DATEN:-/mnt/user/appdata/tagstock}
NAME=${TAGSTOCK_CONTAINER:-tagstock-server}
ABBILD=${TAGSTOCK_ABBILD:-tagstock-server}
PORT=${TAGSTOCK_PORT:-8080}
ZWEIG=${TAGSTOCK_ZWEIG:-claude/android-lager-app-barcode-nfc-qe3kev}
PROJEKT=${TAGSTOCK_PROJEKT:-hunterfast/TagStock}

# Legt Unraid den Container aus der Vorlage an (server/unraid/einrichten.sh),
# kommt er als fertiges Abbild von ghcr.io - dann aktualisiert Unraid selbst.
# Hier neu zu bauen und per docker run anzulegen, machte daraus wieder einen
# "Drittanbieter"-Container ohne Bearbeiten.
if [ "$(docker inspect "$NAME" --format '{{index .Config.Labels "net.unraid.docker.managed"}}' \
        2>/dev/null || true)" = "dockerman" ]; then
    echo "$NAME wird von Unraid verwaltet und laeuft aus dem fertigen Abbild."
    echo "Aktualisieren: Docker-Reiter -> \"Nach Aktualisierungen suchen\" -> \"Aktualisieren\""
    echo "- oder in der TagStock-Oberflaeche unter System."
    exit 0
fi

echo "== Neuen Stand holen"
cd "$QUELLE"

if [ -d .git ]; then
    git pull --ff-only
elif [ -n "$TAGSTOCK_GITHUB_TOKEN" ]; then
    # Von Hand ausgepackt statt geklont: dann holen wir den Stand als Archiv.
    # Das Projekt ist nicht oeffentlich, deshalb mit Zugangsschluessel.
    echo "   Kein Git-Ordner - Archiv wird geladen"
    ARCHIV=$(mktemp -d)
    wget -q --header="Authorization: Bearer $TAGSTOCK_GITHUB_TOKEN" \
        -O "$ARCHIV/quelle.tar.gz" \
        "https://api.github.com/repos/$PROJEKT/tarball/$ZWEIG"
    tar xzf "$ARCHIV/quelle.tar.gz" -C "$ARCHIV"
    NEU=$(find "$ARCHIV" -maxdepth 1 -type d -name '*-*' | head -1)
    [ -d "$NEU/server" ] || { echo "   Archiv sieht nicht wie das Projekt aus" >&2; exit 1; }
    # Nur den Inhalt ersetzen; der Ordner selbst bleibt, damit Pfade stimmen.
    rm -rf "$QUELLE"/* 
    cp -a "$NEU"/. "$QUELLE"/
    rm -rf "$ARCHIV"
else
    cat >&2 <<'HINWEIS'
   Hier liegt kein Git-Ordner, und TAGSTOCK_GITHUB_TOKEN ist nicht gesetzt.
   Zwei Wege:
     a) Einmalig einen Klon anlegen (danach laeuft update.sh von allein):
          cd /mnt/user/appdata
          mv tagstock-quelle tagstock-quelle-alt
          git clone -b <zweig> https://<token>@github.com/hunterfast/TagStock.git tagstock-quelle
     b) Oder das Token setzen und dieses Skript erneut starten:
          TAGSTOCK_GITHUB_TOKEN=github_pat_... sh .../server/update.sh
HINWEIS
    exit 1
fi

echo "== Daten sichern"
mkdir -p "$DATEN/sicherungen"
SICHERUNG="$DATEN/sicherungen/tagstock-$(date +%Y-%m-%d-%H%M).tar.gz"
# --exclude gehoert vor die Pfade; dahinter wirkt es nicht, und GNU tar bricht
# dann mit Fehlerstatus ab. Die Sicherungen selbst kommen nicht mit hinein.
if ! tar czf "$SICHERUNG" --exclude="$(basename "$DATEN")/sicherungen" \
        -C "$(dirname "$DATEN")" "$(basename "$DATEN")"; then
    echo "   Sicherung fehlgeschlagen - es wurde nichts veraendert." >&2
    rm -f "$SICHERUNG"
    exit 1
fi
echo "   $SICHERUNG"

echo "== Abbild bauen"
# Das bisherige Abbild merken: Nach dem Bau verliert es seinen Namen und
# laege sonst als "verwaistes" Abbild herum (Unraid: orphan image).
ALT_ABBILD=$(docker image inspect -f '{{.Id}}' "$ABBILD" 2>/dev/null || true)
docker build --force-rm -t "$ABBILD" "$QUELLE/server"
# Die Zwischenstufe des Baus braucht niemand mehr.
docker image prune -f --filter "label=de.tagstock.abbild=bau" >/dev/null 2>&1 || true

echo "== Container erneuern"
# Wichtig: docker restart startet nur den vorhandenen Container - und der haengt
# weiter am alten Abbild. Nach einem Neubau muss der Container neu erzeugt
# werden, sonst laeuft die alte Fassung einfach weiter. Die Daten liegen im
# Volume und bleiben davon unberuehrt.

if ! docker inspect "$NAME" >/dev/null 2>&1; then
    echo "   Container $NAME gibt es nicht - bitte einmal anlegen," >&2
    echo "   siehe server/INSTALL-UNRAID.md Punkt 4." >&2
    exit 1
fi

COMPOSE_ORDNER=$(docker inspect "$NAME" \
    --format '{{index .Config.Labels "com.docker.compose.project.working_dir"}}')

if [ -n "$COMPOSE_ORDNER" ] && [ "$COMPOSE_ORDNER" != "<no value>" ] \
        && [ -d "$COMPOSE_ORDNER" ]; then
    echo "   ueber docker compose"
    (cd "$COMPOSE_ORDNER" && docker compose up -d)
else
    # Von Hand angelegt: Einstellungen des laufenden Containers uebernehmen.
    UMGEBUNG=$(mktemp)
    docker inspect "$NAME" --format '{{range .Config.Env}}{{println .}}{{end}}' \
        | grep -vE '^(PATH|HOME|HOSTNAME|LANG|LC_ALL|JAVA_HOME|JAVA_VERSION)=' \
        | grep -v '^$' > "$UMGEBUNG"
    HAEFEN=$(docker inspect "$NAME" --format \
        '{{range $port, $bind := .HostConfig.PortBindings}}{{range $bind}}-p {{if .HostIp}}{{.HostIp}}:{{end}}{{.HostPort}}:{{$port}} {{end}}{{end}}')
    ORDNER=$(docker inspect "$NAME" --format '{{range .HostConfig.Binds}}-v {{.}} {{end}}')
    NETZ=$(docker inspect "$NAME" --format '{{.HostConfig.NetworkMode}}')
    NEUSTART=$(docker inspect "$NAME" --format '{{.HostConfig.RestartPolicy.Name}}')
    [ -n "$NEUSTART" ] && [ "$NEUSTART" != "no" ] || NEUSTART=unless-stopped

    echo "   alten Container entfernen (die Daten liegen im Volume)"
    docker rm -f "$NAME" >/dev/null

    echo "   neu anlegen aus dem frischen Abbild"
    # shellcheck disable=SC2086
    docker run -d --name "$NAME" --restart "$NEUSTART" --network "$NETZ" \
        --env-file "$UMGEBUNG" $HAEFEN $ORDNER "$ABBILD" >/dev/null
    rm -f "$UMGEBUNG"
fi

# Erst wenn die neue Fassung laeuft: das alte Abbild und frueher liegen
# gebliebene, namenlose TagStock-Abbilder wegraeumen. Fremde Abbilder bleiben.
aufraeumen() {
    echo "== Alte Abbilder wegraeumen"
    NEU_ABBILD=$(docker image inspect -f '{{.Id}}' "$ABBILD" 2>/dev/null || true)
    if [ -n "$ALT_ABBILD" ] && [ "$ALT_ABBILD" != "$NEU_ABBILD" ]; then
        if docker image rm "$ALT_ABBILD" >/dev/null 2>&1; then
            echo "   altes Abbild entfernt"
        else
            echo "   altes Abbild wird noch von einem Container benutzt - bleibt"
        fi
    fi
    for ETIKETT in "de.tagstock.abbild" "org.opencontainers.image.title=TagStock-Server"; do
        docker image prune -f --filter "label=$ETIKETT" >/dev/null 2>&1 || true
    done
    echo "   keine verwaisten TagStock-Abbilder mehr"
}

echo "== Warten, bis der Server antwortet"
ERWARTET=$(grep -m1 "^version" "$QUELLE/server/build.gradle" \
    | sed "s/[^']*'\([^']*\)'.*/\1/")
i=0
while [ $i -lt 30 ]; do
    ANTWORT=$(wget -q -O- "http://127.0.0.1:$PORT/api/v1/status" 2>/dev/null || true)
    if [ -n "$ANTWORT" ]; then
        echo "   $ANTWORT"
        case "$ANTWORT" in
            *"\"version\":\"$ERWARTET\""*)
                echo "   laeuft: $ERWARTET"
                aufraeumen
                exit 0
                ;;
            *)
                echo "   Achtung: es antwortet nicht die erwartete Fassung $ERWARTET." >&2
                echo "   Auf Unraid hilft: Docker-Reiter, Container anklicken," >&2
                echo "   Edit, unten Apply - das legt ihn aus dem neuen Abbild an." >&2
                exit 1
                ;;
        esac
    fi
    i=$((i + 1))
    sleep 2
done

echo "   Der Server antwortet nicht. Log ansehen:" >&2
echo "   docker logs $NAME --tail 80" >&2
exit 1
