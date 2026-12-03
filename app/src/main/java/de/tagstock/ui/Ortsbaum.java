package de.tagstock.ui;

import androidx.annotation.Nullable;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import de.tagstock.data.Artikel;

/**
 * Der Bestand als Baum: Standort, darunter Lagerort, darunter Behaelter und
 * was darin liegt - so, wie man im Lager sucht. Reine Logik ohne Android,
 * damit sie sich ohne Geraet pruefen laesst.
 */
public final class Ortsbaum {

    public enum Art { ORT, BEHAELTER, ARTIKEL }

    public static final class Knoten {
        public final Art art;
        public final String name;
        /** Bei Behaeltern und Artikeln der Artikel selbst. */
        @Nullable
        public final Artikel artikel;
        /** Zum Merken, was aufgeklappt ist - bleibt beim Neuladen gleich. */
        public final String schluessel;
        public final List<Knoten> kinder = new ArrayList<>();
        /** Gegenstaende darunter, auch in Behaeltern; Behaelter zaehlen nicht mit. */
        public int anzahl;
        /** Wird beim Aufklappen gesetzt. */
        public int tiefe;

        Knoten(Art art, String name, @Nullable Artikel artikel, String schluessel) {
            this.art = art;
            this.name = name;
            this.artikel = artikel;
            this.schluessel = schluessel;
        }

        public boolean hatKinder() {
            return !kinder.isEmpty();
        }
    }

    private Ortsbaum() {
    }

    /**
     * Baut den Baum. Ein Artikel mit Behaelter liegt im Behaelter - auch wenn
     * bei ihm ein anderer Ort steht; der Behaelter weiss es besser. Zeigt die
     * Kette der Behaelter im Kreis, liegt der Artikel an seinem eigenen Ort.
     *
     * @param ohneOrt Name fuer alles ohne Standort; kommt ans Ende.
     */
    public static List<Knoten> bauen(Collection<Artikel> alle, String ohneOrt) {
        Map<String, Artikel> behaelterNachKennung = new HashMap<>();
        for (Artikel a : alle) {
            if (a.istBehaelter && !leer(a.rfidUid)) {
                behaelterNachKennung.put(a.rfidUid.trim(), a);
            }
        }

        Map<String, Knoten> orte = new LinkedHashMap<>();
        Map<String, Knoten> behaelter = new HashMap<>();
        // Erst alle Behaelter, damit der Inhalt sein Ziel findet.
        for (Artikel a : alle) {
            if (a.istBehaelter && !leer(a.rfidUid)) {
                String kennung = a.rfidUid.trim();
                if (!behaelter.containsKey(kennung)) {
                    behaelter.put(kennung, new Knoten(Art.BEHAELTER, name(a), a, "b:" + kennung));
                }
            }
        }

        List<Knoten> wurzeln = new ArrayList<>();
        Knoten ohne = null;
        for (Artikel a : alle) {
            Knoten knoten;
            if (a.istBehaelter && !leer(a.rfidUid)) {
                knoten = behaelter.get(a.rfidUid.trim());
                if (knoten == null || knoten.artikel != a) {
                    // Zwei Behaelter mit derselben Kennung: der zweite als Artikel.
                    knoten = new Knoten(Art.ARTIKEL, name(a), a, "a:" + a.id);
                }
            } else {
                knoten = new Knoten(Art.ARTIKEL, name(a), a, "a:" + a.id);
            }

            Knoten ziel = null;
            if (!leer(a.behaelterKennung) && !imKreis(a, behaelterNachKennung)) {
                ziel = behaelter.get(a.behaelterKennung.trim());
            }
            if (ziel == null) {
                String standort = leer(a.standort) ? null : a.standort.trim();
                if (standort == null) {
                    if (ohne == null) {
                        ohne = new Knoten(Art.ORT, ohneOrt, null, "o:");
                    }
                    ziel = ohne;
                } else {
                    String schluessel = "o:" + standort.toLowerCase(Locale.ROOT);
                    ziel = orte.get(schluessel);
                    if (ziel == null) {
                        ziel = new Knoten(Art.ORT, standort, null, schluessel);
                        orte.put(schluessel, ziel);
                        wurzeln.add(ziel);
                    }
                }
                if (!leer(a.lagerort)) {
                    String lagerort = a.lagerort.trim();
                    String schluessel = ziel.schluessel + "/" + lagerort.toLowerCase(Locale.ROOT);
                    Knoten unter = orte.get(schluessel);
                    if (unter == null) {
                        unter = new Knoten(Art.ORT, lagerort, null, schluessel);
                        orte.put(schluessel, unter);
                        ziel.kinder.add(unter);
                    }
                    ziel = unter;
                }
            }
            ziel.kinder.add(knoten);
        }

        Collator collator = Collator.getInstance(Locale.GERMAN);
        collator.setStrength(Collator.SECONDARY);
        Comparator<Knoten> reihenfolge = (x, y) -> {
            if (x.art != y.art) {
                return Integer.compare(x.art.ordinal(), y.art.ordinal());
            }
            return collator.compare(x.name, y.name);
        };
        wurzeln.sort(reihenfolge);
        if (ohne != null) {
            wurzeln.add(ohne);
        }
        for (Knoten w : wurzeln) {
            ordnenUndZaehlen(w, reihenfolge);
        }
        return wurzeln;
    }

    /**
     * Was zu sehen ist: die Wurzeln und darunter alles, dessen Eltern
     * aufgeklappt sind. Setzt dabei die Tiefe.
     */
    public static List<Knoten> sichtbar(List<Knoten> wurzeln, Set<String> offen) {
        List<Knoten> liste = new ArrayList<>();
        for (Knoten w : wurzeln) {
            sammeln(w, 0, offen, liste);
        }
        return liste;
    }

    /** Alle Schluessel, die sich aufklappen lassen - fuer "Alles aufklappen". */
    public static Set<String> alleAufklappbaren(List<Knoten> wurzeln) {
        Set<String> alle = new HashSet<>();
        for (Knoten w : wurzeln) {
            aufklappbare(w, alle);
        }
        return alle;
    }

    // ------------------------------------------------------------------ intern

    private static void sammeln(Knoten k, int tiefe, Set<String> offen, List<Knoten> liste) {
        k.tiefe = tiefe;
        liste.add(k);
        if (k.hatKinder() && offen.contains(k.schluessel)) {
            for (Knoten kind : k.kinder) {
                sammeln(kind, tiefe + 1, offen, liste);
            }
        }
    }

    private static void aufklappbare(Knoten k, Set<String> alle) {
        if (k.hatKinder()) {
            alle.add(k.schluessel);
            for (Knoten kind : k.kinder) {
                aufklappbare(kind, alle);
            }
        }
    }

    private static int ordnenUndZaehlen(Knoten k, Comparator<Knoten> reihenfolge) {
        k.kinder.sort(reihenfolge);
        int anzahl = 0;
        for (Knoten kind : k.kinder) {
            anzahl += ordnenUndZaehlen(kind, reihenfolge);
        }
        k.anzahl = anzahl;
        return anzahl + (k.art == Art.ARTIKEL ? 1 : 0);
    }

    /** Fuehrt die Kette der Behaelter von diesem Artikel aus im Kreis? */
    private static boolean imKreis(Artikel start, Map<String, Artikel> behaelter) {
        Set<Artikel> gesehen = new HashSet<>();
        gesehen.add(start);
        Artikel jetzt = start;
        while (jetzt != null && !leer(jetzt.behaelterKennung)) {
            jetzt = behaelter.get(jetzt.behaelterKennung.trim());
            if (jetzt != null && !gesehen.add(jetzt)) {
                return true;
            }
        }
        return false;
    }

    private static String name(Artikel a) {
        return a.name == null ? "" : a.name;
    }

    private static boolean leer(@Nullable String s) {
        return s == null || s.trim().isEmpty();
    }
}
