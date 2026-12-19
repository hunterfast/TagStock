package de.tagstock.server.daten;

import de.tagstock.server.modell.Artikel;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/** Artikel eines Teams. */
@Repository
public class ArtikelDaten {

    private final JdbcTemplate jdbc;

    public ArtikelDaten(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final RowMapper<Artikel> MAPPER = (zeile, nummer) -> {
        Artikel artikel = new Artikel();
        artikel.id = zeile.getString("id");
        artikel.teamId = zeile.getString("team_id");
        artikel.rfidUid = zeile.getString("rfid_uid");
        artikel.name = zeile.getString("name");
        artikel.beschreibung = zeile.getString("beschreibung");
        artikel.kategorie = zeile.getString("kategorie");
        artikel.standort = zeile.getString("standort");
        artikel.lagerort = zeile.getString("lagerort");
        artikel.bildUrl = zeile.getString("bild_url");
        artikel.status = zeile.getString("status");
        artikel.verliehenAn = zeile.getString("verliehen_an");
        artikel.rueckgabeDatum = (Long) zeile.getObject("rueckgabe_datum");
        artikel.zuletztGescannt = (Long) zeile.getObject("zuletzt_gescannt");
        artikel.scanWarnung = zeile.getString("scan_warnung");
        artikel.menge = zeile.getInt("menge");
        artikel.istVerpackung = zeile.getInt("ist_verpackung") == 1;
        artikel.packungsGroesse = zeile.getInt("packungs_groesse");
        artikel.angebrochen = zeile.getString("angebrochen");
        artikel.mindestbestand = zeile.getInt("mindestbestand");
        artikel.istBehaelter = zeile.getInt("ist_behaelter") == 1;
        artikel.behaelterArt = zeile.getString("behaelter_art");
        artikel.behaelterKennung = zeile.getString("behaelter_kennung");
        artikel.erstelltAm = zeile.getLong("erstellt_am");
        artikel.geaendertAm = zeile.getLong("geaendert_am");
        artikel.geloescht = zeile.getInt("geloescht") == 1;
        return artikel;
    };

    public List<Artikel> imTeam(String teamId) {
        return jdbc.query("SELECT * FROM artikel WHERE team_id = ? AND geloescht = 0"
                + " ORDER BY geaendert_am DESC", MAPPER, teamId);
    }

    /** Alles, was sich seit dem Zeitpunkt geaendert hat - inklusive Loeschungen. */
    public List<Artikel> geaendertSeit(String teamId, long seit) {
        return jdbc.query("SELECT * FROM artikel WHERE team_id = ? AND geaendert_am > ?"
                + " ORDER BY geaendert_am ASC", MAPPER, teamId, seit);
    }

    public Artikel nachId(String teamId, String id) {
        List<Artikel> treffer = jdbc.query("SELECT * FROM artikel WHERE team_id = ? AND id = ?",
                MAPPER, teamId, id);
        return treffer.isEmpty() ? null : treffer.get(0);
    }

    public Artikel nachKennung(String teamId, String kennung) {
        if (kennung == null || kennung.isEmpty()) {
            return null;
        }
        List<Artikel> treffer = jdbc.query("SELECT * FROM artikel"
                        + " WHERE team_id = ? AND rfid_uid = ? AND geloescht = 0 LIMIT 1",
                MAPPER, teamId, kennung);
        return treffer.isEmpty() ? null : treffer.get(0);
    }

    public Artikel anlegen(Artikel artikel) {
        artikel.id = artikel.id == null ? UUID.randomUUID().toString() : artikel.id;
        long jetzt = System.currentTimeMillis();
        artikel.erstelltAm = artikel.erstelltAm == 0 ? jetzt : artikel.erstelltAm;
        artikel.geaendertAm = jetzt;
        jdbc.update("INSERT INTO artikel (id, team_id, rfid_uid, name, beschreibung, kategorie,"
                        + " standort, lagerort, bild_url, status, verliehen_an, rueckgabe_datum,"
                        + " zuletzt_gescannt, scan_warnung, menge, ist_verpackung,"
                        + " packungs_groesse, angebrochen, mindestbestand, ist_behaelter,"
                        + " behaelter_art, behaelter_kennung, erstellt_am, geaendert_am, geloescht)"
                        + " VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,0)",
                artikel.id, artikel.teamId, leer(artikel.rfidUid), artikel.name,
                artikel.beschreibung, artikel.kategorie, artikel.standort, artikel.lagerort,
                artikel.bildUrl, artikel.status, artikel.verliehenAn, artikel.rueckgabeDatum,
                artikel.zuletztGescannt, artikel.scanWarnung, artikel.menge,
                artikel.istVerpackung ? 1 : 0, artikel.packungsGroesse,
                leer(artikel.angebrochen), mindestbestand(artikel),
                artikel.istBehaelter ? 1 : 0,
                leer(artikel.behaelterArt), leer(artikel.behaelterKennung), artikel.erstelltAm,
                artikel.geaendertAm);
        return artikel;
    }

    public Artikel aktualisieren(Artikel artikel) {
        artikel.geaendertAm = System.currentTimeMillis();
        jdbc.update("UPDATE artikel SET rfid_uid = ?, name = ?, beschreibung = ?, kategorie = ?,"
                        + " standort = ?, lagerort = ?, bild_url = ?, status = ?, verliehen_an = ?,"
                        + " rueckgabe_datum = ?, zuletzt_gescannt = ?, scan_warnung = ?,"
                        + " menge = ?, ist_verpackung = ?, packungs_groesse = ?,"
                        + " angebrochen = ?, mindestbestand = ?, ist_behaelter = ?,"
                        + " behaelter_art = ?,"
                        + " behaelter_kennung = ?, geaendert_am = ?, geloescht = ?"
                        + " WHERE team_id = ? AND id = ?",
                leer(artikel.rfidUid), artikel.name, artikel.beschreibung, artikel.kategorie,
                artikel.standort, artikel.lagerort, artikel.bildUrl, artikel.status,
                artikel.verliehenAn, artikel.rueckgabeDatum, artikel.zuletztGescannt,
                artikel.scanWarnung, artikel.menge, artikel.istVerpackung ? 1 : 0,
                artikel.packungsGroesse, leer(artikel.angebrochen),
                mindestbestand(artikel),
                artikel.istBehaelter ? 1 : 0, leer(artikel.behaelterArt),
                leer(artikel.behaelterKennung), artikel.geaendertAm, artikel.geloescht ? 1 : 0,
                artikel.teamId, artikel.id);
        return artikel;
    }

    private static int mindestbestand(Artikel artikel) {
        return artikel.mindestbestand == null ? 0 : Math.max(0, artikel.mindestbestand);
    }

    /** Loeschen setzt nur ein Merkmal, damit andere Geraete es mitbekommen. */
    public void loeschen(String teamId, String id) {
        jdbc.update("UPDATE artikel SET geloescht = 1, rfid_uid = NULL, geaendert_am = ?"
                + " WHERE team_id = ? AND id = ?", System.currentTimeMillis(), teamId, id);
    }

    /**
     * Der Inhalt liegt woanders - oder nirgends mehr. Wird gebraucht, wenn ein
     * Behaelter eine neue Kennung bekommt (dann zieht der Inhalt mit) oder
     * wenn er verschwindet (dann wird der Inhalt frei).
     */
    public int inhaltUmhaengen(String teamId, String alteKennung, String neueKennung) {
        if (alteKennung == null || alteKennung.isEmpty()) {
            return 0;
        }
        return jdbc.update("UPDATE artikel SET behaelter_kennung = ?, geaendert_am = ?"
                        + " WHERE team_id = ? AND behaelter_kennung = ?",
                leer(neueKennung), System.currentTimeMillis(), teamId, alteKennung);
    }

    /** Was in diesem Behaelter liegt. */
    public List<Artikel> inhaltVon(String teamId, String kennung) {
        return jdbc.query("SELECT * FROM artikel WHERE team_id = ? AND behaelter_kennung = ?"
                + " AND geloescht = 0", MAPPER, teamId, kennung);
    }

    public int anzahl(String teamId) {
        Integer anzahl = jdbc.queryForObject(
                "SELECT COUNT(*) FROM artikel WHERE team_id = ? AND geloescht = 0",
                Integer.class, teamId);
        return anzahl == null ? 0 : anzahl;
    }

    private String leer(String wert) {
        return wert == null || wert.trim().isEmpty() ? null : wert.trim();
    }
}
