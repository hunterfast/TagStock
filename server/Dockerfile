# Bauen und Ausfuehren in einem Rutsch, damit auf dem Server kein JDK noetig ist.
FROM eclipse-temurin:21-jdk AS bau
# Ohne BuildKit bleibt diese Zwischenstufe als namenloses Abbild liegen -
# Unraid zeigt es als "verwaist". Am Etikett findet update.sh sie wieder.
LABEL de.tagstock.abbild="bau"
WORKDIR /bau
COPY gradle gradle
COPY gradlew settings.gradle build.gradle ./
RUN chmod +x gradlew && ./gradlew --no-daemon dependencies --quiet || true
COPY src src
RUN ./gradlew --no-daemon bootJar \
    && sed -n "s/^version *= *'\([^']*\)'.*/\1/p" build.gradle | head -1 > /bau/version.txt

FROM eclipse-temurin:21-jre
LABEL de.tagstock.abbild="server" \
      org.opencontainers.image.title="TagStock-Server" \
      org.opencontainers.image.description="Bestand, Teams und Leih-Anfragen fuer die TagStock-App" \
      org.opencontainers.image.source="https://github.com/hunterfast/TagStock" \
      org.opencontainers.image.url="https://github.com/hunterfast/TagStock" \
      net.unraid.docker.icon="https://raw.githubusercontent.com/hunterfast/TagStock/claude/android-lager-app-barcode-nfc-qe3kev/server/icon.png" \
      net.unraid.docker.webui="http://[IP]:[PORT:8080]/"

# Nicht als root laufen lassen. 99:100 ist auf Unraid "nobody:users", damit der
# Server in /mnt/user/appdata schreiben darf. Ist die Kennung im Basis-Abbild
# schon vergeben, vergibt useradd die naechste freie.
RUN useradd --system --uid 99 --gid 100 --create-home tagstock \
    || useradd --system --create-home tagstock
WORKDIR /app
COPY --from=bau /bau/build/libs/tagstock-server.jar app.jar
# Welche Fassung im Abbild steckt - start.sh vergleicht sie mit einer
# nachgeladenen und nimmt die neuere.
COPY --from=bau /bau/version.txt version.txt
# Der Start entscheidet, welche Fassung laeuft: die aus dem Abbild oder eine
# neuere, die der Server sich selbst ins Volume gelegt hat.
COPY start.sh /app/start.sh

# Die Datenbank liegt im Volume, damit sie Updates ueberlebt.
ENV TAGSTOCK_DB=/data/tagstock.db \
    TAGSTOCK_PORT=8080 \
    TAGSTOCK_SERVER_ORDNER=/data/server \
    JAVA_OPTS=-Xmx256m
VOLUME ["/data"]
EXPOSE 8080

# Gruppe ueber id, weil der Benutzer je nach Basis-Abbild in "users" landet
# oder eine eigene Gruppe bekommt.
RUN mkdir -p /data/server && chmod +x /app/start.sh \
    && chown -R "tagstock:$(id -gn tagstock)" /data /app
USER tagstock

HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=3 \
    CMD wget -q -O- "http://127.0.0.1:${TAGSTOCK_PORT}/api/v1/status" || exit 1

ENTRYPOINT ["/app/start.sh"]
