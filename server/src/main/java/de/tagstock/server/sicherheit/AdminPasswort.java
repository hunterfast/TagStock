package de.tagstock.server.sicherheit;

import de.tagstock.server.api.ApiFehler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Wer das Admin-Passwort kennt, betreut den Server mit: sieht jedes Lager,
 * darf dort alles und spielt Aktualisierungen ein.
 *
 * <p>Das Passwort steht nicht im Quelltext - das Projekt ist oeffentlich -,
 * sondern am Container in TAGSTOCK_ADMIN_PASSWORT. Ohne Eintrag gibt es den
 * Weg nicht. Weil ein kurzes Passwort sich durchprobieren liesse, ist nach
 * fuenf falschen Versuchen fuer eine Viertelstunde Schluss - je Adresse.</p>
 */
@Component
public class AdminPasswort {

    private static final Logger LOG = LoggerFactory.getLogger(AdminPasswort.class);
    static final int VERSUCHE = 5;
    static final long SPERRE_MS = 15 * 60_000L;

    private final byte[] erwartet;
    private final Map<String, Fehlversuche> fehlversuche = new ConcurrentHashMap<>();

    private static final class Fehlversuche {
        int anzahl;
        long ersterAm;
        long gesperrtBis;
    }

    public AdminPasswort(@Value("${tagstock.admin-passwort:}") String passwort) {
        this.erwartet = passwort == null || passwort.isEmpty() ? null : streuwert(passwort);
    }

    public boolean eingerichtet() {
        return erwartet != null;
    }

    /**
     * Wirft, wenn das Passwort nicht stimmt, keines hinterlegt ist oder die
     * Adresse gerade gesperrt ist. Kehrt still zurueck, wenn es passt.
     */
    public void pruefen(String eingabe, String adresse) {
        if (!eingerichtet()) {
            throw ApiFehler.verboten("Am Server ist kein Admin-Passwort hinterlegt"
                    + " (Variable TAGSTOCK_ADMIN_PASSWORT am Container)");
        }
        String wer = adresse == null ? "?" : adresse;
        long jetzt = System.currentTimeMillis();
        Fehlversuche bisher = fehlversuche.get(wer);
        if (bisher != null && bisher.gesperrtBis > jetzt) {
            long minuten = Math.max(1, (bisher.gesperrtBis - jetzt + 59_999) / 60_000);
            throw new ApiFehler(HttpStatus.TOO_MANY_REQUESTS,
                    "Zu viele falsche Versuche – bitte in " + minuten + " Minuten noch einmal");
        }
        // Gleich lange Vergleiche, damit die Antwortzeit nichts verraet.
        if (eingabe != null && MessageDigest.isEqual(streuwert(eingabe), erwartet)) {
            fehlversuche.remove(wer);
            return;
        }
        Fehlversuche neu = fehlversuche.compute(wer, (schluessel, alt) -> {
            Fehlversuche f = alt == null || jetzt - alt.ersterAm > SPERRE_MS
                    ? new Fehlversuche() : alt;
            if (f.anzahl == 0) {
                f.ersterAm = jetzt;
            }
            f.anzahl++;
            if (f.anzahl >= VERSUCHE) {
                f.gesperrtBis = jetzt + SPERRE_MS;
                f.anzahl = 0;
            }
            return f;
        });
        if (neu.gesperrtBis > jetzt) {
            LOG.warn("Admin-Passwort {} Mal falsch von {} - 15 Minuten gesperrt", VERSUCHE, wer);
        }
        throw ApiFehler.verboten("Das Admin-Passwort stimmt nicht");
    }

    private static byte[] streuwert(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException fehlt) {
            throw new IllegalStateException(fehlt);
        }
    }
}
