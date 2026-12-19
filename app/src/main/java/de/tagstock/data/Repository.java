package de.tagstock.data;

import android.content.Context;
import android.database.sqlite.SQLiteConstraintException;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;

import de.tagstock.util.Abgleichplaner;
import de.tagstock.util.Einstellungen;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Einziger Zugriffspunkt auf die Datenbank. Schreibende und lesende Einzelabfragen
 * laufen im Hintergrund, Ergebnisse kommen auf dem Main-Thread zurueck.
 */
public class Repository {

    public interface Callback<T> {
        void onResult(T ergebnis);
    }

    /** Ergebnis des Speicherns; bei belegter Kennung steht der Gegenspieler drin. */
    public static class Speicherergebnis {
        public final boolean erfolgreich;
        public final long id;
        @Nullable
        public final Artikel kennungBelegtVon;

        Speicherergebnis(boolean erfolgreich, long id, @Nullable Artikel kennungBelegtVon) {
            this.erfolgreich = erfolgreich;
            this.id = id;
            this.kennungBelegtVon = kennungBelegtVon;
        }
    }

    private static volatile Repository instance;

    private final AppDatabase db;
    private final ArtikelDao artikelDao;
    private final Context context;
    private final KategorieDao kategorieDao;
    private final ProtokollDao protokollDao;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private Repository(Context context) {
        this.context = context.getApplicationContext();
        db = AppDatabase.getInstance(context);
        artikelDao = db.artikelDao();
        kategorieDao = db.kategorieDao();
        protokollDao = db.protokollDao();
    }

    public static Repository getInstance(Context context) {
        if (instance == null) {
            synchronized (Repository.class) {
                if (instance == null) {
                    instance = new Repository(context);
                }
            }
        }
        return instance;
    }

    // ---------------------------------------------------------------- Abfragen

    public LiveData<List<Artikel>> beobachteArtikel() {
        return artikelDao.beobachteAlle();
    }

    public LiveData<Artikel> beobachteArtikel(long id) {
        return artikelDao.beobachte(id);
    }

    public LiveData<List<Kategorie>> beobachteKategorien() {
        return kategorieDao.beobachteAlle();
    }

    public LiveData<List<Protokoll>> beobachteProtokoll(long artikelId) {
        return protokollDao.beobachteFuerArtikel(artikelId);
    }

    public void ladeArtikel(long id, Callback<Artikel> callback) {
        starte(() -> artikelDao.nachId(id), callback);
    }

    public void ladeAlleArtikel(Callback<List<Artikel>> callback) {
        starte(artikelDao::alle, callback);
    }

    public void ladeKategorien(Callback<List<Kategorie>> callback) {
        starte(kategorieDao::alle, callback);
    }

    /**
     * Direkte Suche nach einer Kennung. Blockiert und gehoert deshalb in einen
     * Hintergrund-Thread - etwa den, in dem ein NFC-Tag verarbeitet wird.
     */
    @androidx.annotation.WorkerThread
    @Nullable
    public Artikel kennungDirekt(String wert) {
        return wert == null || wert.trim().isEmpty() ? null : artikelDao.nachKennung(wert.trim());
    }

    /** Der Artikel mit dieser Kennung - null, wenn keiner sie traegt. */
    public void ladeNachKennung(String kennung, Callback<Artikel> callback) {
        starte(() -> artikelDao.nachKennung(kennung), callback);
    }

    /** Was liegt in diesem Behaelter? */
    public void ladeInhalt(String kennung, Callback<List<Artikel>> callback) {
        starte(() -> artikelDao.inhaltVon(kennung), callback);
    }

    /**
     * Einen Gegenstand in einen Behaelter legen. Gibt false zurueck, wenn das
     * einen Ring ergaebe - der Behaelter laege dann in sich selbst.
     */
    public void einraeumen(Artikel was, Artikel wohin, String nutzer, Callback<Boolean> callback) {
        starte(() -> {
            if (!Behaelterkette.darfHinein(was, wohin, artikelDao::nachKennung)) {
                return false;
            }
            Artikel aktuell = artikelDao.nachId(was.id);
            if (aktuell == null) {
                return false;
            }
            String vorher = aktuell.behaelterKennung;
            String alterStandort = aktuell.standort;
            String alterLagerort = aktuell.lagerort;
            aktuell.behaelterKennung = wohin.rfidUid;
            // Was in der Box liegt, ist dort, wo die Box ist.
            ortVomBehaelter(aktuell);
            aktuell.geaendertAm = System.currentTimeMillis();
            aktuell.offen = true;
            artikelDao.update(aktuell);
            eintragen(aktuell, Protokoll.EINGERAEUMT, benennen(vorher), wohin.name, nutzer);
            ortProtokollieren(aktuell, alterStandort, alterLagerort, nutzer);
            ortWeitergeben(aktuell, nutzer, new HashSet<>());
            return true;
        }, callback);
    }

    /**
     * Entnimmt Stueck und schreibt es ins Protokoll. Faellt der Bestand auf
     * null, wandert der Status auf "nicht vorhanden" - sonst stuende ein
     * leeres Fach weiter als vorhanden da. Gibt zurueck, wie viele
     * tatsaechlich entnommen wurden.
     */
    public void entnehmen(long artikelId, int stueck, String nutzer,
                          Callback<Integer> callback) {
        starte(() -> {
            Artikel artikel = artikelDao.nachId(artikelId);
            if (artikel == null) {
                return 0;
            }
            int vorher = Packungen.gesamt(artikel);
            int genommen = Packungen.entnehmen(artikel, stueck);
            if (genommen == 0) {
                return 0;
            }
            int nachher = Packungen.gesamt(artikel);
            statusNachBestand(artikel, nachher, nutzer);
            merken(artikel);
            eintragen(artikel, Protokoll.ENTNOMMEN, String.valueOf(vorher),
                    String.valueOf(nachher), nutzer);
            return genommen;
        }, callback);
    }

    /**
     * Zugang. Mit Verpackungseinheit zaehlt es Packungen, sonst Stueck - so
     * kauft man ein. Gibt den neuen Gesamtbestand zurueck.
     */
    public void zugang(long artikelId, int anzahl, String nutzer, Callback<Integer> callback) {
        starte(() -> {
            Artikel artikel = artikelDao.nachId(artikelId);
            if (artikel == null || anzahl <= 0) {
                return 0;
            }
            int vorher = Packungen.gesamt(artikel);
            Packungen.zugang(artikel, anzahl);
            int nachher = Packungen.gesamt(artikel);
            statusNachBestand(artikel, nachher, nutzer);
            merken(artikel);
            eintragen(artikel, Protokoll.ZUGANG, String.valueOf(vorher),
                    String.valueOf(nachher), nutzer);
            return nachher;
        }, callback);
    }

    /**
     * Macht eine Entnahme oder einen Zugang rueckgaengig: Menge, offene
     * Packungen und Status stehen danach wieder genau wie vorher. Hat
     * inzwischen jemand anderes etwas geaendert - erkennbar an einer anderen
     * Stueckzahl als direkt danach -, bleibt alles, wie es ist; sonst wuerde
     * dessen Aenderung mit zurueckgedreht. Gibt zurueck, ob es geklappt hat.
     */
    public void mengeZuruecknehmen(Artikel vorher, int nachherGesamt, String nutzer,
                                   Callback<Boolean> callback) {
        starte(() -> {
            Artikel aktuell = artikelDao.nachId(vorher.id);
            if (aktuell == null || Packungen.gesamt(aktuell) != nachherGesamt) {
                return false;
            }
            ArtikelStatus statusDanach = aktuell.status;
            aktuell.menge = vorher.menge;
            aktuell.angebrochen = vorher.angebrochen;
            aktuell.status = vorher.status;
            merken(aktuell);
            eintragen(aktuell, Protokoll.RUECKGAENGIG, String.valueOf(nachherGesamt),
                    String.valueOf(Packungen.gesamt(aktuell)), nutzer);
            if (statusDanach != aktuell.status) {
                eintragen(aktuell, Protokoll.STATUS, schluessel(statusDanach),
                        schluessel(aktuell.status), nutzer);
            }
            return true;
        }, callback);
    }

    /** Eine weitere Packung anbrechen, ohne etwas zu entnehmen. */
    public void packungAnbrechen(long artikelId, String nutzer, Callback<Boolean> callback) {
        starte(() -> {
            Artikel artikel = artikelDao.nachId(artikelId);
            if (artikel == null || !Packungen.anbrechen(artikel)) {
                return false;
            }
            merken(artikel);
            eintragen(artikel, Protokoll.ANGEBROCHEN, null,
                    String.valueOf(artikel.packungsGroesse), nutzer);
            return true;
        }, callback);
    }

    /** Status an den Bestand anpassen, siehe {@link Packungen#statusFuer}. */
    private void statusNachBestand(Artikel artikel, int bestand, String nutzer) {
        ArtikelStatus vorher = artikel.status;
        artikel.status = Packungen.statusFuer(vorher, bestand);
        if (artikel.status != vorher) {
            eintragen(artikel, Protokoll.STATUS, schluessel(vorher),
                    schluessel(artikel.status), nutzer);
        }
    }

    /** Aenderung festhalten und zum Abgleich vormerken. */
    private void merken(Artikel artikel) {
        artikel.geaendertAm = System.currentTimeMillis();
        artikel.offen = true;
        artikelDao.update(artikel);
    }

    /** Fuer die Wolke oben: wie viele Aenderungen noch zum Server muessen. */
    public LiveData<Integer> beobachteOffene() {
        return artikelDao.beobachteOffene();
    }

    /** Wie viele Artikel warten noch auf die Uebertragung zum Server? */
    public void zaehleOffene(Callback<Integer> callback) {
        starte(artikelDao::anzahlOffene, callback);
    }

    /** Sucht den Artikel zu einem gescannten Wert; prueft mehrere Kandidaten. */
    public void findeNachKennung(List<String> werte, Callback<Artikel> callback) {
        starte(() -> {
            for (String wert : werte) {
                if (wert == null || wert.trim().isEmpty()) {
                    continue;
                }
                Artikel treffer = artikelDao.nachKennung(wert.trim());
                if (treffer != null) {
                    return treffer;
                }
            }
            return null;
        }, callback);
    }

    // --------------------------------------------------------------- Schreiben

    /**
     * Legt einen Artikel an oder aktualisiert ihn und schreibt die Aenderungen
     * ins Protokoll. Ist die Kennung schon vergeben, wird nichts gespeichert.
     */
    public void speichern(Artikel neu, @Nullable Artikel vorher, String nutzer,
                          Callback<Speicherergebnis> callback) {
        starte(() -> {
            if (neu.rfidUid != null && !neu.rfidUid.isEmpty()) {
                Artikel belegt = artikelDao.nachKennung(neu.rfidUid);
                if (belegt != null && belegt.id != neu.id) {
                    return new Speicherergebnis(false, 0L, belegt);
                }
            }
            if (vorher != null && vorher.status == neu.status
                    && Packungen.gesamt(vorher) != Packungen.gesamt(neu)) {
                // Wer im Formular die Menge auf 0 setzt, hat nichts mehr -
                // wie beim Entnehmen. Einen von Hand gewaehlten Status laesst
                // das in Ruhe.
                neu.status = Packungen.statusFuer(neu.status, Packungen.gesamt(neu));
            }
            // Liegt er in einem Behaelter, gilt dessen Standort und Lagerort.
            ortVomBehaelter(neu);
            neu.geaendertAm = System.currentTimeMillis();
            neu.offen = true;
            try {
                if (neu.id == 0L) {
                    long id = artikelDao.insert(neu);
                    neu.id = id;
                    eintragen(neu, Protokoll.ANGELEGT, null, neu.name, nutzer);
                    return new Speicherergebnis(true, id, null);
                }
                artikelDao.update(neu);
                inhaltNachziehen(vorher, neu, nutzer);
                // Zieht eine Box um, zieht ihr Inhalt mit.
                ortWeitergeben(neu, nutzer, new HashSet<>());
                if (vorher != null) {
                    protokolliereUnterschiede(vorher, neu, nutzer);
                }
                // Auch eine geaenderte Beschreibung muss zum Server, obwohl sie
                // keinen Protokolleintrag bekommt.
                Abgleichplaner.vormerken(context);
                return new Speicherergebnis(true, neu.id, null);
            } catch (SQLiteConstraintException e) {
                Artikel belegt = neu.rfidUid == null ? null : artikelDao.nachKennung(neu.rfidUid);
                return new Speicherergebnis(false, 0L, belegt);
            }
        }, callback);
    }

    /**
     * Bekommt ein Behaelter eine neue Kennung, zieht sein Inhalt mit; ist er
     * keiner mehr, wird der Inhalt frei. Sonst zeigte er auf ein Moebel, das
     * es so nicht mehr gibt. Der Server macht dasselbe - beide Seiten kommen
     * also zum gleichen Ergebnis, egal wo geaendert wurde.
     */
    private void inhaltNachziehen(@Nullable Artikel vorher, Artikel neu, String nutzer) {
        if (vorher == null || !vorher.istBehaelter) {
            return;
        }
        String alte = leer(vorher.rfidUid);
        String neue = neu.istBehaelter ? leer(neu.rfidUid) : null;
        if (alte == null || alte.equals(neue)) {
            return;
        }
        long jetzt = System.currentTimeMillis();
        for (Artikel drin : artikelDao.inhaltVon(alte)) {
            drin.behaelterKennung = neue;
            drin.geaendertAm = jetzt;
            drin.offen = true;
            artikelDao.update(drin);
            eintragen(drin, Protokoll.EINGERAEUMT, alte, neue, nutzer);
        }
    }

    private String leer(String wert) {
        return wert == null || wert.trim().isEmpty() ? null : wert.trim();
    }

    private void protokolliereUnterschiede(Artikel vorher, Artikel neu, String nutzer) {
        if (!vorher.name.equals(neu.name)) {
            eintragen(neu, Protokoll.NAME, vorher.name, neu.name, nutzer);
        }
        if (vorher.status != neu.status) {
            eintragen(neu, Protokoll.STATUS, schluessel(vorher.status), schluessel(neu.status), nutzer);
        }
        if (!gleich(vorher.standort, neu.standort)) {
            eintragen(neu, Protokoll.STANDORT, vorher.standort, neu.standort, nutzer);
        }
        if (!gleich(vorher.lagerort, neu.lagerort)) {
            eintragen(neu, Protokoll.LAGERORT, vorher.lagerort, neu.lagerort, nutzer);
        }
        int vorherStueck = Packungen.gesamt(vorher);
        int neuStueck = Packungen.gesamt(neu);
        if (vorherStueck != neuStueck) {
            eintragen(neu, Protokoll.MENGE, String.valueOf(vorherStueck),
                    String.valueOf(neuStueck), nutzer);
        }
        if (!gleich(vorher.behaelterKennung, neu.behaelterKennung)) {
            eintragen(neu, Protokoll.EINGERAEUMT, benennen(vorher.behaelterKennung),
                    benennen(neu.behaelterKennung), nutzer);
        }
    }

    /** Im Protokoll soll der Name des Behaelters stehen, nicht seine Kennung. */
    @Nullable
    private String benennen(@Nullable String kennung) {
        if (kennung == null || kennung.isEmpty()) {
            return null;
        }
        Artikel behaelter = artikelDao.nachKennung(kennung);
        return behaelter == null ? kennung : behaelter.name;
    }

    /** Setzt den Status eines Artikels und schreibt einen Protokolleintrag. */
    public void statusSetzen(Artikel artikel, ArtikelStatus status, String nutzer,
                             @Nullable Callback<Boolean> callback) {
        starte(() -> {
            Artikel aktuell = artikelDao.nachId(artikel.id);
            if (aktuell == null || aktuell.status == status) {
                return false;
            }
            ArtikelStatus alt = aktuell.status;
            aktuell.status = status;
            if (status != ArtikelStatus.VERLIEHEN) {
                aktuell.verliehenAn = null;
                aktuell.rueckgabeDatum = null;
            }
            aktuell.geaendertAm = System.currentTimeMillis();
            aktuell.offen = true;
            artikelDao.update(aktuell);
            eintragen(aktuell, Protokoll.STATUS, schluessel(alt), schluessel(status), nutzer);
            return true;
        }, ergebnis -> {
            if (callback != null) {
                callback.onResult(ergebnis);
            }
        });
    }

    /** Setzt den Standort eines Artikels. */
    public void standortSetzen(Artikel artikel, String standort, String nutzer,
                               @Nullable Callback<Boolean> callback) {
        starte(() -> {
            Artikel aktuell = artikelDao.nachId(artikel.id);
            // Was in einer Box liegt, hat ihren Ort - umziehen heisst die Box umziehen.
            if (aktuell == null || gleich(aktuell.standort, standort)
                    || liegtInBehaelter(aktuell)) {
                return false;
            }
            String alt = aktuell.standort;
            aktuell.standort = standort;
            aktuell.geaendertAm = System.currentTimeMillis();
            aktuell.offen = true;
            artikelDao.update(aktuell);
            eintragen(aktuell, Protokoll.STANDORT, alt, standort, nutzer);
            ortWeitergeben(aktuell, nutzer, new HashSet<>());
            return true;
        }, ergebnis -> {
            if (callback != null) {
                callback.onResult(ergebnis);
            }
        });
    }

    /** Setzt den Status mehrerer Artikel in einem Rutsch. */
    public void mehrfachStatus(List<Long> ids, ArtikelStatus status, String nutzer,
                               Callback<Integer> callback) {
        // In einer Transaktion: sonst schreibt SQLite jede Zeile einzeln auf die Platte.
        starte(() -> db.runInTransaction(() -> {
            int geaendert = 0;
            for (Long id : ids) {
                Artikel artikel = artikelDao.nachId(id);
                if (artikel == null || artikel.status == status) {
                    continue;
                }
                ArtikelStatus alt = artikel.status;
                artikel.status = status;
                if (status != ArtikelStatus.VERLIEHEN) {
                    artikel.verliehenAn = null;
                    artikel.rueckgabeDatum = null;
                }
                artikel.geaendertAm = System.currentTimeMillis();
                artikel.offen = true;
                artikelDao.update(artikel);
                eintragen(artikel, Protokoll.STATUS, schluessel(alt), schluessel(status), nutzer);
                geaendert++;
            }
            return geaendert;
        }), callback);
    }

    /** Verschiebt mehrere Artikel an einen anderen Standort. */
    public void mehrfachStandort(List<Long> ids, String standort, String nutzer,
                                 Callback<Integer> callback) {
        starte(() -> db.runInTransaction(() -> {
            int geaendert = 0;
            for (Long id : ids) {
                Artikel artikel = artikelDao.nachId(id);
                // Was in einer Box liegt, zieht mit der Box um - nicht allein.
                if (artikel == null || gleich(artikel.standort, standort)
                        || liegtInBehaelter(artikel)) {
                    continue;
                }
                String alt = artikel.standort;
                artikel.standort = standort;
                artikel.geaendertAm = System.currentTimeMillis();
                artikel.offen = true;
                artikelDao.update(artikel);
                eintragen(artikel, Protokoll.STANDORT, alt, standort, nutzer);
                ortWeitergeben(artikel, nutzer, new HashSet<>());
                geaendert++;
            }
            return geaendert;
        }), callback);
    }

    /**
     * Vermerkt einen Scan: Zeitstempel setzen und - falls der Artikel als nicht
     * vorhanden galt, aber noch Stueck hat - wieder auf vorhanden buchen. Ist
     * der Bestand leer, bleibt er "nicht vorhanden": Die leere Schachtel zu
     * scannen, fuellt sie nicht auf.
     */
    public void alsGescanntBuchen(long artikelId, String nutzer, Callback<Artikel> callback) {
        starte(() -> {
            Artikel artikel = artikelDao.nachId(artikelId);
            if (artikel == null) {
                return null;
            }
            boolean statusWechsel = artikel.status == ArtikelStatus.NICHT_VORHANDEN
                    && Packungen.gesamt(artikel) > 0;
            ArtikelStatus alt = artikel.status;
            if (statusWechsel) {
                artikel.status = ArtikelStatus.VORHANDEN;
            }
            artikel.zuletztGescannt = System.currentTimeMillis();
            artikel.geaendertAm = artikel.zuletztGescannt;
            artikel.offen = true;
            artikelDao.update(artikel);
            if (statusWechsel) {
                eintragen(artikel, Protokoll.STATUS, schluessel(alt),
                        schluessel(ArtikelStatus.VORHANDEN), nutzer);
            } else {
                eintragen(artikel, Protokoll.GESCANNT, null, null, nutzer);
            }
            return artikel;
        }, callback);
    }

    /**
     * Loescht einen Artikel. Kennt ihn der Server schon, wird das vorgemerkt
     * und beim naechsten Abgleich dorthin gemeldet - sonst laege er dort
     * weiter und kaeme beim naechsten vollen Abgleich zurueck.
     */
    public void loeschen(Artikel artikel) {
        starte(() -> {
            Artikel aktuell = artikelDao.nachId(artikel.id);
            if (aktuell == null) {
                return false;
            }
            if (aktuell.serverId != null && Einstellungen.teamId(context) != null) {
                Einstellungen.loeschungVormerken(context, aktuell.serverId);
            }
            // Erst den Inhalt freigeben - sonst zeigt er auf einen Behaelter,
            // den es nicht mehr gibt, und taucht nirgends mehr auf.
            if (aktuell.istBehaelter && aktuell.rfidUid != null && !aktuell.rfidUid.isEmpty()) {
                long jetzt = System.currentTimeMillis();
                for (Artikel drin : artikelDao.inhaltVon(aktuell.rfidUid)) {
                    drin.behaelterKennung = null;
                    drin.geaendertAm = jetzt;
                    drin.offen = true;
                    artikelDao.update(drin);
                }
            }
            artikelDao.delete(aktuell);
            Abgleichplaner.vormerken(context);
            return true;
        }, geloescht -> {
        });
    }

    // -------------------------------------------------------------- Kategorien

    public void kategorieAnlegen(String name, Callback<Boolean> callback) {
        kategorieAnlegen(name, null, callback);
    }

    /** Legt eine Kategorie an; mit Server-Kennung, wenn sie dort schon liegt. */
    public void kategorieAnlegen(String name, @Nullable String serverId,
                                 Callback<Boolean> callback) {
        starte(() -> {
            List<Kategorie> vorhandene = kategorieDao.alle();
            for (Kategorie kategorie : vorhandene) {
                if (kategorie.name.equalsIgnoreCase(name)) {
                    return false;
                }
            }
            Kategorie neue = new Kategorie(name, vorhandene.size());
            neue.serverId = serverId;
            neue.teamId = kategorieTeam(vorhandene);
            return kategorieDao.insert(neue) > 0;
        }, callback);
    }

    @Nullable
    private String kategorieTeam(List<Kategorie> vorhandene) {
        for (Kategorie kategorie : vorhandene) {
            if (kategorie.teamId != null) {
                return kategorie.teamId;
            }
        }
        return null;
    }

    public void kategorieUmbenennen(Kategorie kategorie, String name) {
        executor.execute(() -> {
            kategorie.name = name;
            kategorieDao.update(kategorie);
        });
    }

    public void kategorieLoeschen(Kategorie kategorie) {
        executor.execute(() -> kategorieDao.delete(kategorie));
    }

    public void kategorienVerschieben(List<Kategorie> reihenfolge) {
        executor.execute(() -> {
            for (int i = 0; i < reihenfolge.size(); i++) {
                Kategorie kategorie = reihenfolge.get(i);
                kategorie.reihenfolge = i;
                kategorieDao.update(kategorie);
            }
        });
    }

    // --------------------------------------------------------------- Sicherung

    public void ladeBestand(Callback<Bestand> callback) {
        starte(() -> new Bestand(artikelDao.alle(), kategorieDao.alle(), protokollDao.alle()),
                callback);
    }

    /** Ersetzt den gesamten Bestand durch die eingelesenen Daten. */
    public void bestandErsetzen(Bestand bestand, Callback<Integer> callback) {
        starte(() -> {
            db.runInTransaction(() -> {
                protokollDao.alleLoeschen();
                artikelDao.alleLoeschen();
                kategorieDao.alleLoeschen();
                for (Kategorie kategorie : bestand.kategorien) {
                    kategorieDao.insert(kategorie);
                }
                for (Artikel artikel : bestand.artikel) {
                    artikelDao.insert(artikel);
                }
                for (Protokoll eintrag : bestand.protokoll) {
                    protokollDao.insert(eintrag);
                }
            });
            return bestand.artikel.size();
        }, callback);
    }

    /** Fuegt eingelesene Artikel zum vorhandenen Bestand hinzu. */
    public void bestandErgaenzen(Bestand bestand, Callback<Integer> callback) {
        starte(() -> {
            final int[] neu = {0};
            db.runInTransaction(() -> {
                for (Kategorie kategorie : bestand.kategorien) {
                    kategorie.id = 0;
                    kategorieDao.insert(kategorie);
                }
                for (Artikel artikel : bestand.artikel) {
                    if (artikel.rfidUid != null && artikelDao.nachKennung(artikel.rfidUid) != null) {
                        // Kennung ist schon vergeben - Artikel ohne sie uebernehmen.
                        artikel.rfidUid = null;
                    }
                    artikel.id = 0;
                    artikelDao.insert(artikel);
                    neu[0]++;
                }
            });
            return neu[0];
        }, callback);
    }

    // ------------------------------------------------------------ Behaelterort

    /**
     * Was in einem Behaelter liegt, ist dort, wo der Behaelter ist: Standort
     * und Lagerort kommen von ihm. Gibt true zurueck, wenn sich etwas aendert.
     */
    private boolean ortVomBehaelter(Artikel artikel) {
        Artikel behaelter = behaelterVon(artikel);
        if (behaelter == null) {
            return false;
        }
        boolean anders = !gleich(artikel.standort, behaelter.standort)
                || !gleich(artikel.lagerort, behaelter.lagerort);
        artikel.standort = behaelter.standort;
        artikel.lagerort = behaelter.lagerort;
        return anders;
    }

    private boolean liegtInBehaelter(Artikel artikel) {
        return behaelterVon(artikel) != null;
    }

    @Nullable
    private Artikel behaelterVon(Artikel artikel) {
        String kennung = leer(artikel.behaelterKennung);
        if (kennung == null) {
            return null;
        }
        Artikel behaelter = artikelDao.nachKennung(kennung);
        return behaelter == null || !behaelter.istBehaelter || behaelter.id == artikel.id
                ? null : behaelter;
    }

    /**
     * Zieht ein Behaelter um, zieht sein Inhalt mit - auch eine Box in der Box.
     * Ohne Nutzer (beim Angleichen alter Daten) ohne Protokolleintrag. Gibt
     * zurueck, wie viele Artikel sich geaendert haben.
     */
    private int ortWeitergeben(Artikel behaelter, @Nullable String nutzer, Set<Long> gesehen) {
        String kennung = behaelter.istBehaelter ? leer(behaelter.rfidUid) : null;
        if (kennung == null || !gesehen.add(behaelter.id)) {
            return 0;
        }
        int geaendert = 0;
        long jetzt = System.currentTimeMillis();
        for (Artikel drin : artikelDao.inhaltVon(kennung)) {
            if (drin.id == behaelter.id) {
                continue;
            }
            String alterStandort = drin.standort;
            String alterLagerort = drin.lagerort;
            if (!gleich(alterStandort, behaelter.standort)
                    || !gleich(alterLagerort, behaelter.lagerort)) {
                drin.standort = behaelter.standort;
                drin.lagerort = behaelter.lagerort;
                drin.geaendertAm = jetzt;
                drin.offen = true;
                artikelDao.update(drin);
                if (nutzer != null) {
                    ortProtokollieren(drin, alterStandort, alterLagerort, nutzer);
                }
                geaendert++;
            }
            geaendert += ortWeitergeben(drin, nutzer, gesehen);
        }
        return geaendert;
    }

    private void ortProtokollieren(Artikel artikel, @Nullable String alterStandort,
                                   @Nullable String alterLagerort, String nutzer) {
        if (!gleich(alterStandort, artikel.standort)) {
            eintragen(artikel, Protokoll.STANDORT, alterStandort, artikel.standort, nutzer);
        }
        if (!gleich(alterLagerort, artikel.lagerort)) {
            eintragen(artikel, Protokoll.LAGERORT, alterLagerort, artikel.lagerort, nutzer);
        }
    }

    /**
     * Gleicht den ganzen Bestand an: Alles, was in einem Behaelter liegt, steht
     * danach dort, wo der Behaelter steht. Fuer Daten von vor dieser Regel und
     * von Geraeten mit aelterer App. Laeuft einmal je Start.
     */
    public void orteAngleichen(@Nullable Callback<Integer> callback) {
        starte(() -> {
            int gesamt = 0;
            // Mehrere Durchgaenge, damit auch Boxen in Boxen stimmen.
            for (int runde = 0; runde < 5; runde++) {
                int geaendert = 0;
                for (Artikel behaelter : artikelDao.behaelter()) {
                    geaendert += ortWeitergeben(behaelter, null, new HashSet<>());
                }
                gesamt += geaendert;
                if (geaendert == 0) {
                    break;
                }
            }
            if (gesamt > 0) {
                Abgleichplaner.vormerken(context);
            }
            return gesamt;
        }, ergebnis -> {
            if (callback != null) {
                callback.onResult(ergebnis);
            }
        });
    }

    // ----------------------------------------------------------------- Hilfen

    /**
     * Jede Aenderung landet im Protokoll - und ist damit auch der richtige Ort,
     * um die Uebertragung zum Server vorzumerken. Ohne Netz wartet sie, bis
     * wieder eine Verbindung da ist.
     */
    private void eintragen(Artikel artikel, String aktion, String alt, String neu, String nutzer) {
        protokollDao.insert(Protokoll.fuer(artikel, aktion, alt, neu, nutzer));
        Abgleichplaner.vormerken(context);
    }

    private String schluessel(ArtikelStatus status) {
        return status == null ? null : status.schluessel;
    }

    private boolean gleich(String a, String b) {
        String linke = a == null ? "" : a.trim();
        String rechte = b == null ? "" : b.trim();
        return linke.equals(rechte);
    }

    /**
     * Jede Aufgabe als eine Transaktion: Der Abgleich laeuft in einem eigenen
     * Thread, und so kann er nichts zwischen Lesen und Zurueckschreiben
     * einer Aenderung veraendern - und umgekehrt.
     */
    private <T> void starte(java.util.concurrent.Callable<T> arbeit, Callback<T> callback) {
        executor.execute(() -> {
            final T ergebnis;
            try {
                ergebnis = db.runInTransaction(arbeit);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            mainHandler.post(() -> callback.onResult(ergebnis));
        });
    }
}
