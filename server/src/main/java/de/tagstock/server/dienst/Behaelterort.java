package de.tagstock.server.dienst;

import de.tagstock.server.daten.ArtikelDaten;
import de.tagstock.server.daten.ProtokollDaten;
import de.tagstock.server.modell.Artikel;
import de.tagstock.server.modell.Protokoll;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Set;

/**
 * Was in einem Behaelter liegt, ist dort, wo der Behaelter ist: Standort und
 * Lagerort kommen von ihm. Zieht der Behaelter um, zieht sein Inhalt mit -
 * auch eine Box in der Box. Die App rechnet dasselbe; hier gilt es fuer die
 * Oberflaeche, den Abgleich aelterer Apps und den Bestand von frueher.
 */
@Component
public class Behaelterort implements ApplicationListener<ApplicationReadyEvent> {

    private static final Logger LOG = LoggerFactory.getLogger(Behaelterort.class);

    private final ArtikelDaten artikelDaten;
    private final ProtokollDaten protokollDaten;
    private final JdbcTemplate jdbc;

    public Behaelterort(ArtikelDaten artikelDaten, ProtokollDaten protokollDaten,
                        JdbcTemplate jdbc) {
        this.artikelDaten = artikelDaten;
        this.protokollDaten = protokollDaten;
        this.jdbc = jdbc;
    }

    /** Setzt Standort und Lagerort vom Behaelter, in dem der Artikel liegt. */
    public void uebernehmen(String teamId, Artikel artikel) {
        String kennung = sauber(artikel.behaelterKennung);
        if (kennung == null) {
            return;
        }
        Artikel behaelter = artikelDaten.nachKennung(teamId, kennung);
        if (behaelter == null || !behaelter.istBehaelter || behaelter.id.equals(artikel.id)) {
            return;
        }
        artikel.standort = behaelter.standort;
        artikel.lagerort = behaelter.lagerort;
    }

    /** Gibt den Ort eines Behaelters an seinen Inhalt weiter. Gibt die Zahl der Aenderungen. */
    public int weitergeben(String teamId, Artikel behaelter, String nutzer) {
        return weitergeben(teamId, behaelter, nutzer, new HashSet<>());
    }

    private int weitergeben(String teamId, Artikel behaelter, String nutzer, Set<String> gesehen) {
        String kennung = behaelter.istBehaelter ? sauber(behaelter.rfidUid) : null;
        if (kennung == null || !gesehen.add(behaelter.id)) {
            return 0;
        }
        int geaendert = 0;
        for (Artikel drin : artikelDaten.inhaltVon(teamId, kennung)) {
            if (drin.id.equals(behaelter.id)) {
                continue;
            }
            String alterStandort = drin.standort;
            String alterLagerort = drin.lagerort;
            if (!gleich(alterStandort, behaelter.standort)
                    || !gleich(alterLagerort, behaelter.lagerort)) {
                drin.standort = behaelter.standort;
                drin.lagerort = behaelter.lagerort;
                artikelDaten.aktualisieren(drin);
                if (!gleich(alterStandort, drin.standort)) {
                    protokoll(teamId, drin, "Standort geändert", alterStandort, drin.standort,
                            nutzer);
                }
                if (!gleich(alterLagerort, drin.lagerort)) {
                    protokoll(teamId, drin, "Lagerort geändert", alterLagerort, drin.lagerort,
                            nutzer);
                }
                geaendert++;
            }
            geaendert += weitergeben(teamId, drin, nutzer, gesehen);
        }
        return geaendert;
    }

    /**
     * Gleicht den ganzen Bestand aller Lager an - fuer Daten von vor dieser
     * Regel. Mehrere Durchgaenge, damit auch Boxen in Boxen stimmen. Die
     * Geraete holen sich die Aenderungen beim naechsten Abgleich.
     */
    public int allesAngleichen() {
        long jetzt = System.currentTimeMillis();
        String behaelter = "SELECT %s FROM artikel b WHERE b.team_id = artikel.team_id"
                + " AND b.rfid_uid = artikel.behaelter_kennung AND b.ist_behaelter = 1"
                + " AND b.geloescht = 0 AND b.id <> artikel.id";
        String sql = "UPDATE artikel SET standort = (" + String.format(behaelter, "b.standort")
                + "), lagerort = (" + String.format(behaelter, "b.lagerort")
                + "), geaendert_am = ? WHERE geloescht = 0 AND behaelter_kennung IS NOT NULL"
                + " AND EXISTS (" + String.format(behaelter, "1")
                + " AND (COALESCE(TRIM(b.standort), '') <> COALESCE(TRIM(artikel.standort), '')"
                + " OR COALESCE(TRIM(b.lagerort), '') <> COALESCE(TRIM(artikel.lagerort), '')))";
        int gesamt = 0;
        for (int runde = 0; runde < 5; runde++) {
            int geaendert = jdbc.update(sql, jetzt);
            gesamt += geaendert;
            if (geaendert == 0) {
                break;
            }
        }
        return gesamt;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent ereignis) {
        try {
            int geaendert = allesAngleichen();
            if (geaendert > 0) {
                LOG.info("{} Artikel stehen jetzt dort, wo ihr Behaelter steht", geaendert);
            }
        } catch (RuntimeException fehler) {
            LOG.warn("Orte nicht angeglichen: {}", fehler.getMessage());
        }
    }

    private void protokoll(String teamId, Artikel artikel, String aktion, String alt, String neu,
                           String nutzer) {
        Protokoll eintrag = new Protokoll();
        eintrag.teamId = teamId;
        eintrag.artikelId = artikel.id;
        eintrag.artikelName = artikel.name;
        eintrag.aktion = aktion;
        eintrag.alterWert = alt;
        eintrag.neuerWert = neu;
        eintrag.nutzer = nutzer;
        protokollDaten.anlegen(eintrag);
    }

    private static String sauber(String wert) {
        return wert == null || wert.trim().isEmpty() ? null : wert.trim();
    }

    private static boolean gleich(String a, String b) {
        String links = a == null ? "" : a.trim();
        String rechts = b == null ? "" : b.trim();
        return links.equals(rechts);
    }
}
