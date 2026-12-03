package de.tagstock.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.tagstock.R;
import de.tagstock.data.Artikel;
import de.tagstock.data.ArtikelStatus;
import de.tagstock.data.Packungen;
import de.tagstock.data.Repository;
import de.tagstock.databinding.ActivityOrteBinding;
import de.tagstock.databinding.ItemOrtBinding;
import de.tagstock.util.Einstellungen;
import de.tagstock.util.Formatter;
import de.tagstock.util.Randabstand;

/**
 * Der Bestand nach Orten: Werkstatt, darin Regal A, darin die IKEA-Box und
 * darin, was in der Box liegt. Antippen klappt auf und zu, ein Artikel
 * oeffnet sich.
 */
public class OrteActivity extends AppCompatActivity {

    private static final String ZUSTAND_OFFEN = "offen";

    private ActivityOrteBinding binding;
    private final Set<String> offen = new HashSet<>();
    private boolean offenGeladen;
    private List<Ortsbaum.Knoten> wurzeln = new ArrayList<>();
    private final OrtAdapter adapter = new OrtAdapter();

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        Einstellungen.anwenden(this);
        super.onCreate(savedInstanceState);
        binding = ActivityOrteBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        Randabstand.anwenden(binding.getRoot());

        setSupportActionBar(binding.toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        binding.toolbar.setNavigationOnClickListener(v -> finish());
        setTitle(R.string.orte_titel);

        if (savedInstanceState != null) {
            ArrayList<String> gemerkt = savedInstanceState.getStringArrayList(ZUSTAND_OFFEN);
            if (gemerkt != null) {
                offen.addAll(gemerkt);
                offenGeladen = true;
            }
        }

        binding.recyclerOrte.setLayoutManager(new LinearLayoutManager(this));
        binding.recyclerOrte.setAdapter(adapter);

        Repository.getInstance(this).beobachteArtikel().observe(this, liste -> {
            wurzeln = Ortsbaum.bauen(liste == null ? new ArrayList<>() : liste,
                    getString(R.string.orte_ohne_standort));
            if (!offenGeladen) {
                // Beim ersten Mal sind die Orte offen, Behaelter zu - so sieht
                // man, wo was ist, ohne gleich alles zu sehen.
                for (Ortsbaum.Knoten w : wurzeln) {
                    orteOeffnen(w);
                }
                offenGeladen = true;
            }
            zeichnen();
        });
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putStringArrayList(ZUSTAND_OFFEN, new ArrayList<>(offen));
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_orte, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_aufklappen) {
            offen.addAll(Ortsbaum.alleAufklappbaren(wurzeln));
            zeichnen();
            return true;
        }
        if (item.getItemId() == R.id.action_zuklappen) {
            offen.clear();
            zeichnen();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void orteOeffnen(Ortsbaum.Knoten k) {
        if (k.art != Ortsbaum.Art.ORT) {
            return;
        }
        offen.add(k.schluessel);
        for (Ortsbaum.Knoten kind : k.kinder) {
            orteOeffnen(kind);
        }
    }

    private void zeichnen() {
        adapter.setzen(Ortsbaum.sichtbar(wurzeln, offen));
        binding.textLeer.setVisibility(wurzeln.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void angetippt(Ortsbaum.Knoten k) {
        if (k.hatKinder()) {
            if (!offen.remove(k.schluessel)) {
                offen.add(k.schluessel);
            }
            zeichnen();
        } else if (k.artikel != null) {
            oeffnen(k.artikel);
        }
    }

    private void oeffnen(Artikel artikel) {
        startActivity(ArtikelDetailActivity.intent(this, artikel.id));
    }

    // ------------------------------------------------------------------ Liste

    private class OrtAdapter extends RecyclerView.Adapter<OrtAdapter.Zeile> {

        private List<Ortsbaum.Knoten> knoten = new ArrayList<>();

        void setzen(List<Ortsbaum.Knoten> neu) {
            knoten = neu;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Zeile onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Zeile(ItemOrtBinding.inflate(LayoutInflater.from(parent.getContext()),
                    parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Zeile zeile, int position) {
            zeile.binden(knoten.get(position));
        }

        @Override
        public int getItemCount() {
            return knoten.size();
        }

        class Zeile extends RecyclerView.ViewHolder {
            private final ItemOrtBinding b;
            private int zusatzFarbe;

            Zeile(ItemOrtBinding b) {
                super(b.getRoot());
                this.b = b;
            }

            void binden(Ortsbaum.Knoten k) {
                Context context = b.getRoot().getContext();
                float dichte = context.getResources().getDisplayMetrics().density;
                b.getRoot().setPaddingRelative(Math.round((8 + 22 * k.tiefe) * dichte),
                        0, Math.round(8 * dichte), 0);

                if (k.hatKinder()) {
                    b.imagePfeil.setVisibility(View.VISIBLE);
                    b.imagePfeil.setImageResource(offen.contains(k.schluessel)
                            ? R.drawable.ic_chevron_unten : R.drawable.ic_chevron);
                } else {
                    b.imagePfeil.setVisibility(View.INVISIBLE);
                }
                // Orte und Behaelter mit Symbol, Artikel ohne - so stechen die
                // Ebenen heraus. Der Platz bleibt, damit die Namen fluchten.
                b.imageArt.setVisibility(k.art == Ortsbaum.Art.ARTIKEL
                        ? View.INVISIBLE : View.VISIBLE);
                b.imageArt.setImageResource(k.art == Ortsbaum.Art.ORT
                        ? R.drawable.ic_orte : R.drawable.ic_box);
                b.textName.setText(k.name);
                // Orte und Behaelter kraeftig, Artikel normal.
                b.textName.setTypeface(null, k.art == Ortsbaum.Art.ARTIKEL
                        ? Typeface.NORMAL : Typeface.BOLD);

                if (zusatzFarbe == 0) {
                    zusatzFarbe = b.textZusatz.getCurrentTextColor();
                }
                b.textZusatz.setTextColor(zusatzFarbe);
                if (k.art == Ortsbaum.Art.ARTIKEL && k.artikel != null) {
                    artikelZusatz(context, k.artikel);
                } else {
                    b.textZusatz.setVisibility(View.VISIBLE);
                    b.textZusatz.setText(context.getResources().getQuantityString(
                            R.plurals.orte_anzahl, k.anzahl, k.anzahl));
                }

                b.buttonOeffnen.setVisibility(
                        k.art == Ortsbaum.Art.BEHAELTER ? View.VISIBLE : View.GONE);
                b.buttonOeffnen.setOnClickListener(v -> {
                    if (k.artikel != null) {
                        oeffnen(k.artikel);
                    }
                });
                b.getRoot().setOnClickListener(v -> angetippt(k));
                b.getRoot().setOnLongClickListener(v -> {
                    if (k.artikel == null) {
                        return false;
                    }
                    oeffnen(k.artikel);
                    return true;
                });
            }

            /** Wie viel da ist - Einzelstuecke brauchen keine Zahl, ausser es wird knapp. */
            private void artikelZusatz(Context context, Artikel a) {
                int gesamt = Packungen.gesamt(a);
                boolean verpackung = a.istVerpackung && a.packungsGroesse > 0;
                String text;
                int farbe = zusatzFarbe;
                if (a.status != ArtikelStatus.VORHANDEN) {
                    text = Formatter.statusLabel(context, a.status);
                    farbe = ContextCompat.getColor(context, a.status.farbeRes);
                } else if (gesamt == 0) {
                    text = context.getString(R.string.menge_leer);
                    farbe = ContextCompat.getColor(context, R.color.status_fehlt);
                } else if (verpackung || a.menge != 1 || a.istNachzukaufen()) {
                    text = context.getString(R.string.orte_stueck, gesamt);
                    if (a.istNachzukaufen()) {
                        farbe = ContextCompat.getColor(context, R.color.status_nachkaufen);
                    }
                } else {
                    text = null;
                }
                b.textZusatz.setVisibility(text == null ? View.GONE : View.VISIBLE);
                b.textZusatz.setText(text);
                b.textZusatz.setTextColor(farbe);
            }
        }
    }
}
