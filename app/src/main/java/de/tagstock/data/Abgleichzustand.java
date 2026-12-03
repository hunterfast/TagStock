package de.tagstock.data;

import androidx.annotation.Nullable;

/** Was der Abgleich gerade tut und wie es zuletzt ausging - fuer die Wolke oben. */
public final class Abgleichzustand {

    public final boolean laeuft;
    /** Wann zuletzt alles geklappt hat (Uhr des Geraets); 0, wenn noch nie. */
    public final long letzterErfolg;
    /** Warum der letzte Versuch nicht geklappt hat - null, wenn er geklappt hat. */
    @Nullable
    public final String fehler;
    public final boolean unerreichbar;

    public Abgleichzustand(boolean laeuft, long letzterErfolg, @Nullable String fehler,
                           boolean unerreichbar) {
        this.laeuft = laeuft;
        this.letzterErfolg = letzterErfolg;
        this.fehler = fehler;
        this.unerreichbar = unerreichbar;
    }
}
