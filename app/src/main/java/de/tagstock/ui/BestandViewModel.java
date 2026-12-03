package de.tagstock.ui;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import de.tagstock.data.Artikel;
import de.tagstock.data.ArtikelStatus;
import de.tagstock.data.Repository;

/** Bestandsliste mit Suche, Filtern nach Status, Kategorie und Standort - und Sortierung. */
public class BestandViewModel extends AndroidViewModel {

    public static final String ALLE = "alle";

    /**
     * Wonach die Liste geordnet ist. Standard ist der Name: Nach "zuletzt
     * geaendert" sprang die Liste, sobald jemand auf einem anderen Handy
     * etwas aenderte - der Artikel rutschte nach oben, waehrend man las.
     */
    public enum Sortierung {
        NAME, STANDORT, MENGE, GEAENDERT;

        public static Sortierung aus(@Nullable String name) {
            for (Sortierung wert : values()) {
                if (wert.name().equals(name)) {
                    return wert;
                }
            }
            return NAME;
        }
    }

    private final Repository repository;
    private final MediatorLiveData<List<Artikel>> gefiltert = new MediatorLiveData<>();
    private final MediatorLiveData<List<Artikel>> alle = new MediatorLiveData<>();

    private List<Artikel> bestand = Collections.emptyList();
    private String suche = "";
    @Nullable
    private ArtikelStatus status;
    private String kategorie = ALLE;
    private String standort = ALLE;
    private boolean nurNachkaufen;
    private Sortierung sortierung;

    public BestandViewModel(@NonNull Application application) {
        super(application);
        repository = Repository.getInstance(application);
        sortierung = Sortierung.aus(de.tagstock.util.Einstellungen.sortierung(application));
        LiveData<List<Artikel>> quelle = repository.beobachteArtikel();
        gefiltert.addSource(quelle, artikel -> {
            bestand = artikel == null ? Collections.emptyList() : artikel;
            alle.setValue(bestand);
            anwenden();
        });
    }

    public LiveData<List<Artikel>> getGefiltert() {
        return gefiltert;
    }

    /** Ungefilterte Liste - fuer Zahlen, Banner und Auswahllisten. */
    public LiveData<List<Artikel>> getAlle() {
        return alle;
    }

    public void setSuche(String wert) {
        suche = wert == null ? "" : wert.trim().toLowerCase(Locale.getDefault());
        anwenden();
    }

    public void setStatus(@Nullable ArtikelStatus wert) {
        status = wert;
        anwenden();
    }

    @Nullable
    public ArtikelStatus getStatus() {
        return status;
    }

    public void setKategorie(String wert) {
        kategorie = wert == null ? ALLE : wert;
        anwenden();
    }

    public String getKategorie() {
        return kategorie;
    }

    public void setStandort(String wert) {
        standort = wert == null ? ALLE : wert;
        anwenden();
    }

    public String getStandort() {
        return standort;
    }

    public void setNurNachkaufen(boolean wert) {
        nurNachkaufen = wert;
        anwenden();
    }

    public boolean isNurNachkaufen() {
        return nurNachkaufen;
    }

    public void setSortierung(Sortierung wert) {
        sortierung = wert;
        de.tagstock.util.Einstellungen.setzeSortierung(getApplication(), wert.name());
        anwenden();
    }

    public Sortierung getSortierung() {
        return sortierung;
    }

    public boolean hatBestand() {
        return !bestand.isEmpty();
    }

    /** Kategorien, die im Bestand tatsaechlich vorkommen. */
    public List<String> verwendeteKategorien() {
        return verschiedene(true);
    }

    public List<String> verwendeteStandorte() {
        return verschiedene(false);
    }

    private List<String> verschiedene(boolean kategorien) {
        List<String> werte = new ArrayList<>();
        for (Artikel artikel : bestand) {
            String wert = kategorien ? artikel.kategorie : artikel.standort;
            if (wert != null && !wert.trim().isEmpty() && !werte.contains(wert)) {
                werte.add(wert);
            }
        }
        Collections.sort(werte, String.CASE_INSENSITIVE_ORDER);
        return werte;
    }

    private void anwenden() {
        List<Artikel> liste = filtern(bestand, suche, status, kategorie, standort, nurNachkaufen);
        sortieren(liste, sortierung);
        gefiltert.setValue(liste);
    }

    /** Filterlogik - ausgelagert, damit sie sich pruefen laesst. */
    public static List<Artikel> filtern(List<Artikel> quelle, String suche,
                                        @Nullable ArtikelStatus status,
                                        String kategorie, String standort) {
        return filtern(quelle, suche, status, kategorie, standort, false);
    }

    public static List<Artikel> filtern(List<Artikel> quelle, String suche,
                                        @Nullable ArtikelStatus status,
                                        String kategorie, String standort,
                                        boolean nurNachkaufen) {
        List<Artikel> ergebnis = new ArrayList<>();
        for (Artikel artikel : quelle) {
            if (status != null && artikel.status != status) {
                continue;
            }
            if (nurNachkaufen && !artikel.istNachzukaufen()) {
                continue;
            }
            if (!ALLE.equals(kategorie) && !gleich(artikel.kategorie, kategorie)) {
                continue;
            }
            if (!ALLE.equals(standort) && !gleich(artikel.standort, standort)) {
                continue;
            }
            if (!suche.isEmpty() && !passt(artikel, suche)) {
                continue;
            }
            ergebnis.add(artikel);
        }
        return ergebnis;
    }

    /** Ordnet die Liste an Ort und Stelle. Bei Gleichstand entscheidet der Name. */
    public static void sortieren(List<Artikel> liste, Sortierung sortierung) {
        Collator sprache = Collator.getInstance(Locale.GERMAN);
        sprache.setStrength(Collator.SECONDARY);
        Comparator<Artikel> nachName = (a, b) -> sprache.compare(
                a.name == null ? "" : a.name, b.name == null ? "" : b.name);
        Comparator<Artikel> ordnung;
        switch (sortierung) {
            case STANDORT:
                ordnung = Comparator.<Artikel, String>comparing(a -> a.standort,
                                (a, b) -> vergleichOhneLeere(sprache, a, b))
                        .thenComparing(a -> a.lagerort, (a, b) -> vergleichOhneLeere(sprache, a, b))
                        .thenComparing(nachName);
                break;
            case MENGE:
                // Wenig zuerst - das ist, was man nachkaufen muss.
                ordnung = Comparator.comparingInt(Artikel::gesamtStueck).thenComparing(nachName);
                break;
            case GEAENDERT:
                ordnung = Comparator.comparingLong((Artikel a) -> a.geaendertAm).reversed()
                        .thenComparing(nachName);
                break;
            default:
                ordnung = nachName;
        }
        Collections.sort(liste, ordnung);
    }

    /** Leere Werte ans Ende - "ohne Standort" interessiert zuletzt. */
    private static int vergleichOhneLeere(Collator sprache, @Nullable String a,
                                          @Nullable String b) {
        boolean ohneA = a == null || a.trim().isEmpty();
        boolean ohneB = b == null || b.trim().isEmpty();
        if (ohneA || ohneB) {
            return ohneA == ohneB ? 0 : (ohneA ? 1 : -1);
        }
        return sprache.compare(a, b);
    }

    public static boolean passt(Artikel artikel, String suche) {
        return enthaelt(artikel.name, suche)
                || enthaelt(artikel.rfidUid, suche)
                || enthaelt(artikel.standort, suche)
                || enthaelt(artikel.lagerort, suche)
                || enthaelt(artikel.kategorie, suche)
                || enthaelt(artikel.beschreibung, suche)
                || enthaelt(artikel.verliehenAn, suche)
                || enthaelt(artikel.behaelterArt, suche);
    }

    /**
     * Enthaelt-Pruefung ohne Ruecksicht auf Gross- und Kleinschreibung - und ohne
     * fuer jedes Feld eine kleingeschriebene Kopie anzulegen. Bei jedem Tastendruck
     * laeuft das ueber den ganzen Bestand, da zaehlt jede Zuweisung.
     */
    private static boolean enthaelt(@Nullable String wert, String suche) {
        if (wert == null) {
            return false;
        }
        int letzte = wert.length() - suche.length();
        for (int i = 0; i <= letzte; i++) {
            if (wert.regionMatches(true, i, suche, 0, suche.length())) {
                return true;
            }
        }
        return false;
    }

    private static boolean gleich(@Nullable String wert, String erwartet) {
        return wert != null && wert.equals(erwartet);
    }
}
