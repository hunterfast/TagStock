package de.tagstock;

import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.widget.NestedScrollView;
import androidx.lifecycle.MutableLiveData;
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
import org.robolectric.shadows.ShadowDialog;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

import de.tagstock.data.Abgleich;
import de.tagstock.data.Abgleichzustand;
import de.tagstock.data.AppDatabase;
import de.tagstock.data.Artikel;
import de.tagstock.data.ArtikelDao;
import de.tagstock.data.ArtikelStatus;
import de.tagstock.data.Protokoll;
import de.tagstock.data.ProtokollDao;
import de.tagstock.ui.ArtikelDetailActivity;
import de.tagstock.ui.MainActivity;
import de.tagstock.ui.OrteActivity;
import de.tagstock.ui.ScanFragment;
import de.tagstock.util.Einstellungen;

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
    private long wago;
    @androidx.annotation.Nullable
    private ServerSocket server;
    @androidx.annotation.Nullable
    private ReentrantLock sperre;

    @Before
    public void vorbereiten() throws Exception {
        Assume.assumeTrue("Nur auf Wunsch", ZIEL != null && !ZIEL.isEmpty());
        context = ApplicationProvider.getApplicationContext();
        //noinspection ResultOfMethodCallIgnored
        new File(ZIEL).mkdirs();
        shelly = imHintergrund(this::beispielBestand);
    }

    @After
    public void aufraeumen() throws IOException {
        hintergrund.shutdownNow();
        if (sperre != null && sperre.isHeldByCurrentThread()) {
            sperre.unlock();
        }
        if (server != null) {
            server.close();
        }
        if (context == null) {
            return;
        }
        Einstellungen.abmelden(context);
        AppDatabase.getInstance(context).close();
        AppDatabase.resetInstance();
    }

    @Test
    public void bildschirme() throws Exception {
        ActivityController<MainActivity> haupt =
                Robolectric.buildActivity(MainActivity.class).setup();
        foto(haupt.get(), "1-bestand");

        versuche("1b-einkaufsliste", () -> {
            haupt.get().findViewById(R.id.headerNachkaufen).performClick();
            foto(haupt.get(), "1b-einkaufsliste");
            haupt.get().findViewById(R.id.headerNachkaufen).performClick();
        });
        versuche("1c-sortieren", () -> {
            haupt.get().findViewById(R.id.buttonSortieren).performClick();
            fotoMitDialog(haupt.get(), "1c-sortieren");
            schliessen();
        });

        versuche("4-scannen", () -> {
            BottomNavigationView leiste = haupt.get().findViewById(R.id.bottomNavigation);
            leiste.setSelectedItemId(R.id.tab_scan);
            foto(haupt.get(), "4-scannen");
        });
        versuche("4b-entnehmen", () -> {
            ScanFragment scan = (ScanFragment) haupt.get().getSupportFragmentManager()
                    .findFragmentByTag("scan");
            if (scan != null) {
                scan.entnehmenStarten();
            }
            foto(haupt.get(), "4b-entnehmen");
        });
        versuche("7-neu", () -> {
            BottomNavigationView leiste = haupt.get().findViewById(R.id.bottomNavigation);
            leiste.setSelectedItemId(R.id.tab_neu);
            foto(haupt.get(), "7-neu-geraet");
            ganz(haupt.get(), "7-neu-geraet-ganz");
            haupt.get().findViewById(R.id.buttonArtBehaelter).performClick();
            foto(haupt.get(), "7b-neu-behaelter");
            ganz(haupt.get(), "7b-neu-behaelter-ganz");
        });
        haupt.pause().stop().destroy();

        versuche("5-orte", () -> {
            ActivityController<OrteActivity> orte =
                    Robolectric.buildActivity(OrteActivity.class).setup();
            warten();
            shadowOf(orte.get()).clickMenuItem(R.id.action_aufklappen);
            foto(orte.get(), "5-orte");
            orte.pause().stop().destroy();
        });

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

        versuche("2b-entnehmen", () -> {
            ActivityController<ArtikelDetailActivity> klemmen = Robolectric.buildActivity(
                    ArtikelDetailActivity.class, ArtikelDetailActivity.intent(context, wago))
                    .setup();
            warten();
            klemmen.get().findViewById(R.id.buttonEntnehmen).performClick();
            fotoMitDialog(klemmen.get(), "2b-entnehmen");
            Dialog frage = ShadowDialog.getLatestDialog();
            if (frage instanceof AlertDialog) {
                ((AlertDialog) frage).getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            }
            foto(klemmen.get(), "2c-rueckgaengig");
            klemmen.pause().stop().destroy();
        });

        versuche("6-team", this::imTeam);
    }

    /**
     * Mit Server und Team: die Wolke oben und der Reiter "Anfragen" mit Zahl.
     * Ein kleiner Server im Test beantwortet die Anfragen; der Abgleich selbst
     * bleibt still, damit die Beispieldaten bleiben, wie sie sind.
     */
    @SuppressWarnings("unchecked")
    private void imTeam() throws Exception {
        server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        ServerSocket annahme = server;
        Thread faden = new Thread(() -> {
            while (!annahme.isClosed()) {
                try (Socket verbindung = annahme.accept()) {
                    anfragenBeantworten(verbindung);
                } catch (IOException fertig) {
                    // Test vorbei.
                }
            }
        });
        faden.setDaemon(true);
        faden.start();
        Einstellungen.setzeServer(context, "http://127.0.0.1:" + server.getLocalPort(), "demo");
        Einstellungen.setzeTeam(context, "team1", "Werkstatt", "admin");

        sperre = (ReentrantLock) statisch(Abgleich.class, "SPERRE");
        sperre.lock();
        ((MutableLiveData<Abgleichzustand>) statisch(Abgleich.class, "ZUSTAND")).setValue(
                new Abgleichzustand(false, System.currentTimeMillis() - 2 * 60_000L, null,
                        false));

        ActivityController<MainActivity> haupt =
                Robolectric.buildActivity(MainActivity.class).setup();
        for (int i = 0; i < 3; i++) {
            warten();
        }
        foto(haupt.get(), "6-team");
        versuche("6b-abgleich", () -> {
            shadowOf(haupt.get()).clickMenuItem(R.id.action_abgleich);
            fotoMitDialog(haupt.get(), "6b-abgleich");
            schliessen();
        });
        haupt.pause().stop().destroy();
    }

    private void anfragenBeantworten(Socket verbindung) throws IOException {
        InputStream ein = verbindung.getInputStream();
        // Kopf lesen bis zur Leerzeile - ein GET hat keinen Inhalt.
        StringBuilder zeile = new StringBuilder();
        int zeichen;
        while ((zeichen = ein.read()) != -1) {
            if (zeichen == '\n') {
                if (zeile.length() == 0) {
                    break;
                }
                zeile.setLength(0);
            } else if (zeichen != '\r') {
                zeile.append((char) zeichen);
            }
        }
        byte[] daten = ("[{\"id\":\"a1\",\"status\":\"offen\"},"
                + "{\"id\":\"a2\",\"status\":\"offen\"},"
                + "{\"id\":\"a3\",\"status\":\"erledigt\"}]")
                .getBytes(StandardCharsets.UTF_8);
        OutputStream aus = verbindung.getOutputStream();
        aus.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\n"
                + "Content-Length: " + daten.length + "\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
        aus.write(daten);
        aus.flush();
    }

    private static Object statisch(Class<?> klasse, String name) throws Exception {
        Field feld = klasse.getDeclaredField(name);
        feld.setAccessible(true);
        return feld.get(null);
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
        s.mindestbestand = 30;
        long id = artikel.insert(s);

        Artikel wago = neu("WAGO 221-413", "Elektronik", "Werkstatt", "Regal A");
        wago.menge = 3;
        wago.mindestbestand = 10;
        wago.behaelterKennung = "BOX-03";
        this.wago = artikel.insert(wago);

        Artikel kabel = neu("Patchkabel 2 m", "Elektronik", "Werkstatt", "Regal B");
        kabel.menge = 12;
        artikel.insert(kabel);

        Artikel binder = neu("Kabelbinder 200 mm", "Verbrauchsmaterial", "Keller", null);
        binder.menge = 0;
        binder.status = ArtikelStatus.NICHT_VORHANDEN;
        binder.mindestbestand = 100;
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

    /** Der Bildschirm abgedunkelt und darueber der offene Dialog - wie auf dem Handy. */
    private void fotoMitDialog(Activity activity, String name) throws Exception {
        warten();
        View unten = activity.getWindow().getDecorView();
        int breite = unten.getWidth();
        int hoehe = unten.getHeight();
        Bitmap bild = Bitmap.createBitmap(breite, hoehe, Bitmap.Config.ARGB_8888);
        Canvas leinwand = new Canvas(bild);
        leinwand.drawColor(Color.WHITE);
        unten.draw(leinwand);
        leinwand.drawColor(0x99000000);
        Dialog dialog = ShadowDialog.getLatestDialog();
        if (dialog != null && dialog.isShowing() && dialog.getWindow() != null) {
            View oben = dialog.getWindow().getDecorView();
            int rand = Math.round(24 * activity.getResources().getDisplayMetrics().density);
            int dialogBreite = oben.getWidth() > 0 && oben.getWidth() < breite
                    ? oben.getWidth() : breite - 2 * rand;
            if (oben.getWidth() != dialogBreite || oben.getHeight() == 0) {
                oben.measure(View.MeasureSpec.makeMeasureSpec(dialogBreite,
                                View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(hoehe - 2 * rand,
                                View.MeasureSpec.AT_MOST));
                oben.layout(0, 0, oben.getMeasuredWidth(), oben.getMeasuredHeight());
            }
            leinwand.save();
            leinwand.translate((breite - oben.getWidth()) / 2f,
                    (hoehe - oben.getHeight()) / 2f);
            oben.draw(leinwand);
            leinwand.restore();
        }
        try (FileOutputStream aus = new FileOutputStream(new File(ZIEL, name + ".png"))) {
            bild.compress(Bitmap.CompressFormat.PNG, 100, aus);
        }
    }

    private void schliessen() throws InterruptedException {
        Dialog dialog = ShadowDialog.getLatestDialog();
        if (dialog != null && dialog.isShowing()) {
            dialog.dismiss();
        }
        warten();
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
