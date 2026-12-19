package de.tagstock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.lang.reflect.Field;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import de.tagstock.data.AppDatabase;
import de.tagstock.data.Artikel;
import de.tagstock.data.ArtikelDao;
import de.tagstock.data.Repository;

/**
 * Was in einem Behaelter liegt, steht dort, wo der Behaelter steht - beim
 * Speichern, beim Einraeumen, beim Umziehen der Box und fuer alten Bestand.
 */
@RunWith(RobolectricTestRunner.class)
public class BehaelterortTest {

    private Context context;
    private Repository repository;
    private ArtikelDao dao;
    /** Room will nicht im Hauptthread gefragt werden. */
    private final ExecutorService hintergrund = Executors.newSingleThreadExecutor();

    @After
    public void aufraeumen() throws Exception {
        hintergrund.shutdownNow();
        if (context == null) {
            return;
        }
        // Das Repository haelt die Datenbank - fuer andere Tests wieder frei machen.
        Field instanz = Repository.class.getDeclaredField("instance");
        instanz.setAccessible(true);
        instanz.set(null, null);
        AppDatabase.getInstance(context).close();
        AppDatabase.resetInstance();
    }

    @Test
    public void ortKommtVomBehaelter() throws Exception {
        context = ApplicationProvider.getApplicationContext();
        repository = Repository.getInstance(context);
        dao = AppDatabase.getInstance(context).artikelDao();

        Artikel box = artikel("IKEA-Box", "Werkstatt", "Regal A");
        box.istBehaelter = true;
        box.rfidUid = "BOX-1";
        long boxId = speichern(box, null);
        Artikel schublade = artikel("Schublade", null, null);
        schublade.istBehaelter = true;
        schublade.rfidUid = "SCH-1";
        schublade.behaelterKennung = "BOX-1";
        long schubladeId = speichern(schublade, null);

        // Wer etwas in die Box legt, muss den Ort nicht kennen.
        Artikel shelly = artikel("Shelly", "Keller", "Fach 9");
        shelly.behaelterKennung = "BOX-1";
        long shellyId = speichern(shelly, null);
        assertOrt(shellyId, "Werkstatt", "Regal A");
        Artikel bits = artikel("Bits", null, null);
        bits.behaelterKennung = "SCH-1";
        long bitsId = speichern(bits, null);
        assertOrt(bitsId, "Werkstatt", "Regal A");

        // Die Box zieht um: alles darin zieht mit, auch die Schublade samt Inhalt.
        Artikel vorher = hole(boxId);
        Artikel umgezogen = vorher.kopie();
        umgezogen.standort = "Garage";
        umgezogen.lagerort = "Regal C";
        speichern(umgezogen, vorher);
        assertOrt(shellyId, "Garage", "Regal C");
        assertOrt(schubladeId, "Garage", "Regal C");
        assertOrt(bitsId, "Garage", "Regal C");
        assertTrue("Umzug muss zum Server", hole(bitsId).offen);

        // Allein umziehen geht nicht - der Ort gehoert der Box.
        Artikel shellyJetzt = hole(shellyId);
        Boolean allein = warte(fertig ->
                repository.standortSetzen(shellyJetzt, "Dachboden", "Ben", fertig));
        assertFalse(allein);
        assertOrt(shellyId, "Garage", "Regal C");

        // Einraeumen bringt den Ort mit.
        Artikel kabel = artikel("Kabel", "Flur", null);
        long kabelId = speichern(kabel, null);
        Artikel kabelJetzt = hole(kabelId);
        Artikel boxJetzt = hole(boxId);
        Boolean eingeraeumt = warte(fertig -> repository.einraeumen(kabelJetzt, boxJetzt,
                "Ben", fertig));
        assertTrue(eingeraeumt);
        assertOrt(kabelId, "Garage", "Regal C");

        // Alter Bestand: drin, aber woanders eingetragen - wird angeglichen.
        Artikel alt = hole(bitsId);
        alt.standort = "Irgendwo";
        alt.lagerort = null;
        imHintergrund(() -> {
            dao.update(alt);
            return null;
        });
        Integer angeglichen = warte(fertig -> repository.orteAngleichen(fertig));
        assertEquals(Integer.valueOf(1), angeglichen);
        assertOrt(bitsId, "Garage", "Regal C");
        Integer nochmal = warte(fertig -> repository.orteAngleichen(fertig));
        assertEquals(Integer.valueOf(0), nochmal);
    }

    // ----------------------------------------------------------- Hilfsmittel

    private Artikel artikel(String name, String standort, String lagerort) {
        Artikel a = new Artikel();
        a.name = name;
        a.standort = standort;
        a.lagerort = lagerort;
        return a;
    }

    private long speichern(Artikel neu, Artikel vorher) throws Exception {
        Repository.Speicherergebnis ergebnis = warte(fertig ->
                repository.speichern(neu, vorher, "Ben", fertig));
        assertTrue(ergebnis.erfolgreich);
        return ergebnis.id;
    }

    private Artikel hole(long id) throws Exception {
        return imHintergrund(() -> dao.nachId(id));
    }

    private <T> T imHintergrund(Callable<T> arbeit) throws Exception {
        return hintergrund.submit(arbeit).get(30, TimeUnit.SECONDS);
    }

    private void assertOrt(long id, String standort, String lagerort) throws Exception {
        Artikel a = hole(id);
        assertEquals(a.name, standort, a.standort);
        if (lagerort == null) {
            assertNull(a.name, a.lagerort);
        } else {
            assertEquals(a.name, lagerort, a.lagerort);
        }
    }

    /** Das Repository arbeitet im Hintergrund und meldet sich im Hauptthread. */
    private <T> T warte(Consumer<Repository.Callback<T>> aufruf) throws Exception {
        AtomicReference<T> ergebnis = new AtomicReference<>();
        AtomicBoolean fertig = new AtomicBoolean();
        aufruf.accept(wert -> {
            ergebnis.set(wert);
            fertig.set(true);
        });
        for (int i = 0; i < 500 && !fertig.get(); i++) {
            Thread.sleep(10);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertTrue("Keine Antwort vom Repository", fertig.get());
        return ergebnis.get();
    }
}
