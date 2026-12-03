package de.tagstock.ui;

import android.view.View;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.google.android.material.snackbar.Snackbar;

import de.tagstock.R;
import de.tagstock.data.Artikel;
import de.tagstock.data.Repository;
import de.tagstock.util.Einstellungen;

/**
 * Nach einer Entnahme oder einem Zugang: unten eine Leiste mit
 * "Rueckgaengig". Wer sich vertippt hat, muss nicht nachrechnen - die Menge
 * steht danach wieder genau so da wie vorher, offene Packungen eingeschlossen.
 */
final class Rueckgaengig {

    /** Lange genug, um es zu bemerken; kurz genug, um nicht zu stoeren. */
    private static final int DAUER_MS = 6000;

    private Rueckgaengig() {
    }

    /**
     * @param vorher         der Artikel, wie er vor der Aenderung war
     * @param nachherGesamt  Stueck danach - daran ist zu erkennen, ob inzwischen
     *                       noch jemand etwas geaendert hat
     * @param ueber          wird die Leiste sonst verdeckt (untere Navigation),
     *                       erscheint sie darueber
     */
    static void anbieten(View wurzel, @Nullable View ueber, String meldung, Artikel vorher,
                         int nachherGesamt, @Nullable Runnable danach) {
        Snackbar leiste = Snackbar.make(wurzel, meldung, DAUER_MS);
        if (ueber != null) {
            leiste.setAnchorView(ueber);
        }
        leiste.setAction(R.string.rueckgaengig, v ->
                Repository.getInstance(wurzel.getContext()).mengeZuruecknehmen(vorher,
                        nachherGesamt, Einstellungen.nutzer(wurzel.getContext()), geklappt -> {
                            if (!geklappt) {
                                Toast.makeText(wurzel.getContext(),
                                        R.string.rueckgaengig_nicht_moeglich,
                                        Toast.LENGTH_LONG).show();
                            }
                            if (danach != null) {
                                danach.run();
                            }
                        }));
        leiste.show();
    }
}
