package de.tagstock;

import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;

import androidx.core.widget.NestedScrollView;
import androidx.test.core.app.ApplicationProvider;

import com.google.android.material.bottomnavigation.BottomNavigationView;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import de.tagstock.data.AppDatabase;
import de.tagstock.data.Artikel;
import de.tagstock.data.ArtikelDao;
import de.tagstock.data.ArtikelStatus;
import de.tagstock.data.Protokoll;
import de.tagstock.data.ProtokollDao;
import de.tagstock.ui.ArtikelDetailActivity;
import de.tagstock.ui.MainActivity;

/**
 * Bildschirmfotos der App mit Beispieldaten - gezeichnet von Robolectric,
 * ohne Handy und ohne Emulator. Laeuft nur auf Wunsch: Die CI setzt
 * TAGSTOCK_BILDER auf einen Ordner, wenn "[bilder]" in der Commit-Nachricht
 * steht, und legt die Bilder danach in der Veroeffentlichung
 * "bildschirmfotos" ab.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-rDE-w393dp-h852dp-xhdpi")
public class BildschirmfotoTest {

    private static final String ZIEL = System.getenv("TAGSTOCK_BILDER");
    private static final long TAG = 24L * 60 * 60 * 1000;

    private Context context;
    private final ExecutorService hintergrund = Executors.newSingleThreadExecutor();
    private long shelly;

    @Before
    public void vorbereiten() throws Exception {
        Assume.assumeTrue("Nur auf Wunsch", ZIEL != null && !ZIEL.isEmpty());
        context = ApplicationProvider.getApplicationContext();
        //noinspection ResultOfMethodCallIgnored
        new File(ZIEL).mkdirs();
        shelly = imHintergrund(this::beispielBestand);
    }

    @After
    public void aufraeumen() {
        hintergrund.shutdownNow();
        if (context == null) {
            return;
        }
        AppDatabase.getInstance(context).close();
        AppDatabase.resetInstance();
    }

    @Test
    public void bildschirme() throws Exception {
        ActivityController<MainActivity> haupt =
                Robolectric.buildActivity(MainActivity.class).setup();
        foto(haupt.get(), "1-bestand");

        versuche("4-scannen", () -> {
            BottomNavigationView leiste = haupt.get().findViewById(R.id.bottomNavigation);
            leiste.setSelectedItemId(R.id.tab_scan);
            foto(haupt.get(), "4-scannen");
        });
        haupt.pause().stop().destroy();

        ActivityController<ArtikelDetailActivity> detail = Robolectric.buildActivity(
                ArtikelDetailActivity.class, ArtikelDetailActivity.intent(context, shelly)).setup();
        foto(detail.get(), "2-artikel");
        ganz(detail.get(), "2-artikel-ganz");

        versuche("3-bearbeiten", () -> {
            shadowOf(detail.get()).clickMenuItem(R.id.action_bearbeiten);
            foto(detail.get(), "3-bearbeiten");
            ganz(detail.get(), "3-bearbeiten-ganz");
        });
        detail.pause().stop().destroy();
    }

    // ------------------------------------------------------------ Beispiele

    private long beispielBestand() {
        AppDatabase db = AppDatabase.getInstance(context);
        ArtikelDao artikel = db.artikelDao();
        ProtokollDao protokoll = db.protokollDao();
        long jetzt = System.currentTimeMillis();

        Artikel box = neu("IKEA-Box Elektrokleinkram", "Elektronik", "Werkstatt", "Regal A");
        box.istBehaelter = true;
        box.behaelterArt = "Box";
        box.rfidUid = "BOX-03";
        artikel.insert(box);

        Artikel s = neu("Shelly 1 Gen4", "Elektronik", "Werkstatt", "Regal A");
        s.istVerpackung = true;
        s.packungsGroesse = 4;
        s.menge = 5;
        s.angebrochen = "2,3";
        s.rfidUid = "4260752330017";
        s.beschreibung = "Unterputz-Relais mit WLAN, 4er-Pack";
        s.behaelterKennung = "BOX-03";
        s.zuletztGescannt = jetzt - 2 * TAG;
        s.geaendertAm = jetzt - 60_000;
        long id = artikel.insert(s);

        Artikel wago = neu("WAGO 221-413", "Elektronik", "Werkstatt", "Regal A");
        wago.menge = 3;
        wago.behaelterKennung = "BOX-03";
        artikel.insert(wago);

        Artikel kabel = neu("Patchkabel 2 m", "Elektronik", "Werkstatt", "Regal B");
        kabel.menge = 12;
        artikel.insert(kabel);

        Artikel binder = neu("Kabelbinder 200 mm", "Verbrauchsmaterial", "Keller", null);
        binder.menge = 0;
        binder.status = ArtikelStatus.NICHT_VORHANDEN;
        artikel.insert(binder);

        Artikel schrauber = neu("Akkuschrauber Bosch", "Werkzeug", "Werkstatt", "Schrank");
        schrauber.status = ArtikelStatus.VERLIEHEN;
        schrauber.verliehenAn = "Anna";
        schrauber.rueckgabeDatum = jetzt + 3 * TAG;
        artikel.insert(schrauber);

        Artikel leiter = neu("Stehleiter 6 Stufen", "Werkzeug", "Garage", null);
        artikel.insert(leiter);

        Artikel schublade = neu("Schublade Bits & Bohrer", "Werkzeug", "Werkstatt", "Werkbank");
        schublade.istBehaelter = true;
        schublade.behaelterArt = "Schublade";
        schublade.rfidUid = "SCH-01";
        artikel.insert(schublade);

        Artikel bits = neu("Bit-Satz 32-teilig", "Werkzeug", "Werkstatt", "Werkbank");
        bits.behaelterKennung = "SCH-01";
        artikel.insert(bits);

        eintrag(protokoll, id, "Artikel erstellt", null, "Shelly 1 Gen4", "Ben", jetzt - 9 * TAG);
        eintrag(protokoll, id, "Zugang", "12", "28", "Ben", jetzt - 5 * TAG);
        eintrag(protokoll, id, "Entnommen", "28", "26", "Anna", jetzt - 2 * TAG);
        eintrag(protokoll, id, "Packung angebrochen", null, "4", "Anna", jetzt - 2 * TAG + 1000);
        eintrag(protokoll, id, "Entnommen", "26", "25", "Ben", jetzt - 60_000);
        return id;
    }

    private Artikel neu(String name, String kategorie, String standort, String lagerort) {
        Artikel a = new Artikel();
        a.name = name;
        a.kategorie = kategorie;
        a.standort = standort;
        a.lagerort = lagerort;
        a.offen = false;
        return a;
    }

    private void eintrag(ProtokollDao dao, long artikelId, String aktion, String alt, String neu,
                         String nutzer, long zeitpunkt) {
        Protokoll p = new Protokoll();
        p.artikelId = artikelId;
        p.artikelName = "Shelly 1 Gen4";
        p.aktion = aktion;
        p.alterWert = alt;
        p.neuerWert = neu;
        p.nutzer = nutzer;
        p.zeitpunkt = zeitpunkt;
        p.offen = false;
        dao.insert(p);
    }

    // ------------------------------------------------------------- Zeichnen

    private interface Schritt {
        void tun() throws Exception;
    }

    /** Ein Bildschirm, der hier nicht zu zeichnen ist, soll die anderen nicht verhindern. */
    private void versuche(String name, Schritt schritt) {
        try {
            schritt.tun();
        } catch (Throwable fehler) {
            System.err.println("Kein Bild " + name + ": " + fehler);
        }
    }

    /** Was man auf dem Handy sieht. */
    private void foto(Activity activity, String name) throws Exception {
        warten();
        View wurzel = activity.getWindow().getDecorView();
        speichern(wurzel, wurzel.getWidth(), wurzel.getHeight(), name);
    }

    /** Die ganze Seite, auch was erst beim Blaettern kommt. */
    private void ganz(Activity activity, String name) throws Exception {
        warten();
        View blatt = groessteRolle(activity.getWindow().getDecorView());
        if (blatt == null) {
            return;
        }
        View inhalt = ((ViewGroup) blatt).getChildAt(0);
        speichern(inhalt, inhalt.getWidth(), inhalt.getHeight(), name);
    }

    private View groessteRolle(View ansicht) {
        View beste = null;
        if ((ansicht instanceof ScrollView || ansicht instanceof NestedScrollView)
                && ansicht.isShown() && ((ViewGroup) ansicht).getChildCount() > 0) {
            beste = ansicht;
        }
        if (ansicht instanceof ViewGroup) {
            ViewGroup gruppe = (ViewGroup) ansicht;
            for (int i = 0; i < gruppe.getChildCount(); i++) {
                View kandidat = groessteRolle(gruppe.getChildAt(i));
                if (kandidat != null && (beste == null
                        || ((ViewGroup) kandidat).getChildAt(0).getHeight()
                        > ((ViewGroup) beste).getChildAt(0).getHeight())) {
                    beste = kandidat;
                }
            }
        }
        return beste;
    }

    private void speichern(View ansicht, int breite, int hoehe, String name) throws Exception {
        Bitmap bild = Bitmap.createBitmap(Math.max(1, breite), Math.max(1, hoehe),
                Bitmap.Config.ARGB_8888);
        Canvas leinwand = new Canvas(bild);
        leinwand.drawColor(Color.WHITE);
        ansicht.draw(leinwand);
        try (FileOutputStream aus = new FileOutputStream(new File(ZIEL, name + ".png"))) {
            bild.compress(Bitmap.CompressFormat.PNG, 100, aus);
        }
    }

    /** Room liefert im Hintergrund, Android zeichnet im Hauptthread - beides abwarten. */
    private void warten() throws InterruptedException {
        for (int i = 0; i < 30; i++) {
            shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(40);
        }
    }

    private <T> T imHintergrund(Callable<T> arbeit) throws Exception {
        return hintergrund.submit(arbeit).get(30, TimeUnit.SECONDS);
    }
}
