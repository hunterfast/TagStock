package de.tagstock.ui;

import android.app.Activity;
import android.text.Editable;
import android.text.Html;
import android.text.TextWatcher;
import android.view.View;

import androidx.annotation.Nullable;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;

import de.tagstock.R;
import de.tagstock.data.Artikel;
import de.tagstock.data.Packungen;
import de.tagstock.databinding.DialogMengeBinding;

/**
 * "Wie viele?" - fuer Entnehmen und Zugang, aus der Artikelansicht wie beim
 * Scannen. Vorgabe ist eins, das ist der haeufigste Fall; mehr geht ueber die
 * Knoepfe oder durch Eintippen. Darunter steht, was danach noch da ist.
 */
final class Mengenwahl {

    interface Antwort {
        void anzahl(int anzahl);
    }

    private Mengenwahl() {
    }

    static void fragen(Activity activity, Artikel artikel, boolean entnahme, Antwort antwort,
                       @Nullable Runnable abgebrochen) {
        int vorhanden = Packungen.gesamt(artikel);
        boolean verpackung = artikel.istVerpackung && artikel.packungsGroesse > 0;
        DialogMengeBinding maske = DialogMengeBinding.inflate(activity.getLayoutInflater());

        maske.textKopf.setText(entnahme
                ? activity.getString(R.string.entnehmen_kopf, artikel.name, vorhanden)
                : activity.getString(verpackung ? R.string.zugang_kopf_packungen
                : R.string.zugang_kopf_stueck, artikel.name));
        maske.textHinweis.setVisibility(entnahme && verpackung ? View.VISIBLE : View.GONE);
        maske.editAnzahl.setText("1");

        Runnable danach = () -> {
            int anzahl = gelesen(maske.editAnzahl);
            int rest = entnahme
                    ? Math.max(0, vorhanden - anzahl)
                    : vorhanden + anzahl * (verpackung ? artikel.packungsGroesse : 1);
            maske.textDanach.setText(Html.fromHtml(
                    activity.getString(R.string.entnehmen_danach, rest),
                    Html.FROM_HTML_MODE_LEGACY));
        };
        danach.run();
        maske.buttonWeniger.setOnClickListener(v -> {
            maske.editAnzahl.setText(String.valueOf(Math.max(1, gelesen(maske.editAnzahl) - 1)));
            danach.run();
        });
        maske.buttonMehr.setOnClickListener(v -> {
            maske.editAnzahl.setText(String.valueOf(gelesen(maske.editAnzahl) + 1));
            danach.run();
        });
        maske.editAnzahl.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                danach.run();
            }
        });

        boolean[] beantwortet = {false};
        new MaterialAlertDialogBuilder(activity)
                .setTitle(entnahme ? R.string.entnehmen_titel : R.string.zugang_titel)
                .setView(maske.getRoot())
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(entnahme ? R.string.entnehmen : R.string.zugang,
                        (dialog, welcher) -> {
                            beantwortet[0] = true;
                            antwort.anzahl(gelesen(maske.editAnzahl));
                        })
                .setOnDismissListener(dialog -> {
                    if (!beantwortet[0] && abgebrochen != null) {
                        abgebrochen.run();
                    }
                })
                .show();
    }

    private static int gelesen(TextInputEditText eingabe) {
        String roh = eingabe.getText() == null ? "" : eingabe.getText().toString().trim();
        if (roh.isEmpty()) {
            return 1;
        }
        try {
            return Math.max(1, Integer.parseInt(roh));
        } catch (NumberFormatException unbrauchbar) {
            return 1;
        }
    }
}
