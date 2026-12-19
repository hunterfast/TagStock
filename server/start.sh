#!/bin/sh
# Startet den Server - und zwar die neueste Fassung, die vorliegt.
#
# Im Abbild steckt eine Fassung (/app/app.jar, Version in /app/version.txt).
# Hat sich der Server selbst aktualisiert, liegt eine weitere im Volume. Es
# laeuft die neuere der beiden: Kommt per Unraid ein neueres Abbild, wird die
# alte nachgeladene beiseitegelegt; ist die nachgeladene neuer, laeuft sie.
#
# Startet die nachgeladene Fassung dreimal hintereinander nicht, wird sie
# beiseitegelegt und wieder die aus dem Abbild genommen. Ein misslungenes
# Update legt den Server also nicht lahm.
set -e

ABBILD=${TAGSTOCK_ABBILD_ORDNER:-/app}
LAGER=${TAGSTOCK_SERVER_ORDNER:-/data/server}
ABBILD_JAR="$ABBILD/app.jar"
NEUE_JAR="$LAGER/tagstock-server.jar"
ZAEHLER="$LAGER/startversuche"
GRENZE=3

mkdir -p "$LAGER" 2>/dev/null || true

# true, wenn Version $1 neuer ist als $2 (1.10.0 > 1.9.3).
neuer() {
    [ "$1" != "$2" ] && [ "$(printf '%s\n%s\n' "$1" "$2" | sort -V | tail -n 1)" = "$1" ]
}

ABBILD_VERSION=$(cat "$ABBILD/version.txt" 2>/dev/null || true)
LAGER_VERSION=$(sed -n 's/.*"version" *: *"\([^"]*\)".*/\1/p' "$LAGER/server.json" \
    2>/dev/null | head -n 1 || true)

if [ -f "$NEUE_JAR" ] && [ -n "$ABBILD_VERSION" ] && [ -n "$LAGER_VERSION" ] \
        && ! neuer "$LAGER_VERSION" "$ABBILD_VERSION"; then
    echo "TagStock: das Abbild bringt $ABBILD_VERSION mit, nachgeladen ist $LAGER_VERSION."
    echo "TagStock: die nachgeladene Fassung ist ueberholt und wird beiseitegelegt."
    mv "$NEUE_JAR" "$NEUE_JAR.ueberholt" 2>/dev/null || rm -f "$NEUE_JAR"
    # Auch der Weg zurueck fuehrte nur auf etwas noch Aelteres.
    rm -f "$LAGER/tagstock-server-vorher.jar" "$LAGER/server.json" "$ZAEHLER"
fi

JAR="$ABBILD_JAR"
if [ -f "$NEUE_JAR" ]; then
    VERSUCHE=$(cat "$ZAEHLER" 2>/dev/null || echo 0)
    case "$VERSUCHE" in
        ''|*[!0-9]*) VERSUCHE=0 ;;
    esac
    if [ "$VERSUCHE" -ge "$GRENZE" ]; then
        echo "TagStock: die nachgeladene Fassung startet nicht ($VERSUCHE Versuche)." >&2
        echo "TagStock: sie wird beiseitegelegt, es laeuft wieder die aus dem Abbild." >&2
        mv "$NEUE_JAR" "$NEUE_JAR.startet-nicht" 2>/dev/null || rm -f "$NEUE_JAR"
        rm -f "$ZAEHLER"
    else
        echo $((VERSUCHE + 1)) > "$ZAEHLER" 2>/dev/null || true
        JAR="$NEUE_JAR"
    fi
fi

echo "TagStock startet aus $JAR"
# shellcheck disable=SC2086
exec java $JAVA_OPTS -jar "$JAR"
