package de.tagstock.server.api;

import de.tagstock.server.daten.BenutzerDaten;
import de.tagstock.server.daten.TeamDaten;
import de.tagstock.server.modell.Benutzer;
import de.tagstock.server.modell.Team;
import de.tagstock.server.sicherheit.AdminPasswort;
import de.tagstock.server.sicherheit.Passwoerter;
import de.tagstock.server.sicherheit.Tokens;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Registrierung, Anmeldung und Auskunft ueber das eigene Konto. */
@RestController
@RequestMapping("/api/v1")
public class AuthController {

    private static final Logger LOG = LoggerFactory.getLogger(AuthController.class);

    /** Eingabe fuer Registrierung und Anmeldung. */
    public static class Zugangsdaten {
        public String email;
        public String name;
        public String passwort;
        public String code;
        /** Freiwillig: wer es kennt, wird Admin des Servers. */
        public String adminPasswort;
    }

    private final BenutzerDaten benutzerDaten;
    private final TeamDaten teamDaten;
    private final Passwoerter passwoerter;
    private final Tokens tokens;
    private final AdminPasswort adminPasswort;

    @Value("${tagstock.token-gueltigkeit-tage:180}")
    private int gueltigkeitTage;

    @Value("${tagstock.registrierungs-code:}")
    private String registrierungsCode;

    public AuthController(BenutzerDaten benutzerDaten, TeamDaten teamDaten,
                          Passwoerter passwoerter, Tokens tokens, AdminPasswort adminPasswort) {
        this.benutzerDaten = benutzerDaten;
        this.teamDaten = teamDaten;
        this.passwoerter = passwoerter;
        this.tokens = tokens;
        this.adminPasswort = adminPasswort;
    }

    @PostMapping("/auth/registrieren")
    public Map<String, Object> registrieren(HttpServletRequest anfrage,
                                            @RequestBody Zugangsdaten daten) {
        String email = pflicht(daten.email, "E-Mail").toLowerCase();
        String passwort = pflicht(daten.passwort, "Passwort");
        if (passwort.length() < 8) {
            throw ApiFehler.ungueltig("Das Passwort braucht mindestens 8 Zeichen");
        }
        // Wer das Admin-Passwort angibt, muss es auch kennen - sonst wird
        // gar kein Konto angelegt, statt still eines ohne Adminrechte.
        boolean alsAdmin = daten.adminPasswort != null && !daten.adminPasswort.isEmpty();
        if (alsAdmin) {
            adminPasswort.pruefen(daten.adminPasswort, anfrage.getRemoteAddr());
        }
        // Der erste Zugang darf immer angelegt werden; danach greift der Code,
        // sofern einer gesetzt ist. Das Admin-Passwort wiegt schwerer als der Code.
        boolean ersterZugang = benutzerDaten.anzahl() == 0;
        if (!ersterZugang && !alsAdmin && registrierungsCode != null
                && !registrierungsCode.isEmpty() && !registrierungsCode.equals(daten.code)) {
            throw ApiFehler.verboten("Registrierung nur mit gültigem Code");
        }
        if (benutzerDaten.nachEmail(email) != null) {
            throw ApiFehler.konflikt("Diese E-Mail ist bereits vergeben");
        }
        String name = daten.name == null || daten.name.trim().isEmpty()
                ? email : daten.name.trim();
        // Das erste Konto betreut den Server und sieht damit jedes Lager -
        // ebenso jedes, das sich mit dem Admin-Passwort anmeldet.
        Benutzer benutzer = benutzerDaten.anlegen(email, name, passwoerter.hashen(passwort),
                ersterZugang || alsAdmin);
        if (alsAdmin) {
            LOG.info("Neues Konto {} betreut jetzt den Server (Admin-Passwort)", email);
        }
        return antwort(benutzer);
    }

    @PostMapping("/auth/anmelden")
    public Map<String, Object> anmelden(@RequestBody Zugangsdaten daten) {
        String email = pflicht(daten.email, "E-Mail").toLowerCase();
        Benutzer benutzer = benutzerDaten.nachEmail(email);
        if (benutzer == null || !passwoerter.passt(daten.passwort, benutzer.passwort)) {
            throw new ApiFehler(org.springframework.http.HttpStatus.UNAUTHORIZED,
                    "E-Mail oder Passwort stimmt nicht");
        }
        return antwort(benutzer);
    }

    @PostMapping("/auth/abmelden")
    public Map<String, Object> abmelden(HttpServletRequest anfrage) {
        String kopf = anfrage.getHeader("Authorization");
        if (kopf != null && kopf.startsWith("Bearer ")) {
            benutzerDaten.sitzungBeenden(tokens.hash(kopf.substring(7).trim()));
        }
        return Map.of("abgemeldet", true);
    }

    @GetMapping("/ich")
    public Map<String, Object> ich(HttpServletRequest anfrage) {
        Benutzer benutzer = angemeldeter(anfrage);
        List<Team> teams = teamDaten.fuerBenutzer(benutzer.id);
        Map<String, Object> ergebnis = new HashMap<>();
        ergebnis.put("benutzer", benutzer);
        ergebnis.put("teams", teams);
        return ergebnis;
    }

    /**
     * Ein bestehendes Konto wird Admin des Servers - wenn es das
     * Admin-Passwort kennt. Danach sieht es in der Oberflaeche alles,
     * Aktualisierungen eingeschlossen.
     */
    @PostMapping("/ich/admin")
    public Map<String, Object> adminWerden(HttpServletRequest anfrage,
                                           @RequestBody Zugangsdaten daten) {
        Benutzer benutzer = angemeldeter(anfrage);
        if (benutzer.verwalter) {
            return Map.of("benutzer", benutzer);
        }
        adminPasswort.pruefen(daten.adminPasswort != null ? daten.adminPasswort
                : daten.passwort, anfrage.getRemoteAddr());
        benutzerDaten.verwalterSetzen(benutzer.id, true);
        benutzer.verwalter = true;
        LOG.info("Konto {} betreut jetzt den Server (Admin-Passwort)", benutzer.email);
        return Map.of("benutzer", benutzer);
    }

    @PostMapping("/ich/name")
    public Map<String, Object> namenAendern(HttpServletRequest anfrage,
                                            @RequestBody Zugangsdaten daten) {
        Benutzer benutzer = angemeldeter(anfrage);
        String name = pflicht(daten.name, "Name");
        benutzerDaten.namenAendern(benutzer.id, name);
        benutzer.name = name;
        return Map.of("benutzer", benutzer);
    }

    private Benutzer angemeldeter(HttpServletRequest anfrage) {
        Benutzer benutzer = de.tagstock.server.sicherheit.Angemeldet.aus(anfrage);
        if (benutzer == null) {
            throw ApiFehler.anmeldungNoetig();
        }
        return benutzer;
    }

    /** Legt eine Sitzung an und gibt Token samt Konto zurueck. */
    private Map<String, Object> antwort(Benutzer benutzer) {
        String token = tokens.neu();
        long gueltigBis = System.currentTimeMillis()
                + (long) gueltigkeitTage * 24 * 60 * 60 * 1000;
        benutzerDaten.abgelaufeneAufraeumen(System.currentTimeMillis());
        benutzerDaten.sitzungAnlegen(tokens.hash(token), benutzer.id, gueltigBis);

        Map<String, Object> ergebnis = new HashMap<>();
        ergebnis.put("token", token);
        ergebnis.put("gueltigBis", gueltigBis);
        ergebnis.put("benutzer", benutzer);
        ergebnis.put("teams", teamDaten.fuerBenutzer(benutzer.id));
        return ergebnis;
    }

    private String pflicht(String wert, String feld) {
        if (wert == null || wert.trim().isEmpty()) {
            throw ApiFehler.ungueltig(feld + " fehlt");
        }
        return wert.trim();
    }
}
