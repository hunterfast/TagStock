package de.tagstock.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.tagstock.R;
import de.tagstock.data.Artikel;
import de.tagstock.data.Packungen;
import de.tagstock.databinding.ItemArtikelBinding;
import de.tagstock.util.Formatter;
import de.tagstock.util.FotoLader;

/** Artikelkarte mit Foto, Status, Zusatzzeile und Auswahlmodus. */
public class ArtikelAdapter extends ListAdapter<Artikel, ArtikelAdapter.ArtikelHolder> {

    public interface Listener {
        void onArtikelClick(Artikel artikel);

        void onArtikelLongClick(Artikel artikel);
    }

    private final Listener listener;
    private final Set<Long> ausgewaehlt = new HashSet<>();
    private boolean auswahlModus;

    /**
     * Kennung -> Name des Behaelters. In der Zeile soll "in Ikea-Box blau"
     * stehen und nicht die nackte Kennung; der Behaelter selbst kann dabei
     * durchaus weggefiltert sein.
     */
    private Map<String, String> behaelterNamen = new HashMap<>();

    public ArtikelAdapter(Listener listener) {
        super(DIFF);
        this.listener = listener;
    }

    /** Namen der Behaelter nachreichen - kommt aus der ungefilterten Liste. */
    public void behaelterKennen(@Nullable List<Artikel> alle) {
        Map<String, String> namen = new HashMap<>();
        if (alle != null) {
            for (Artikel artikel : alle) {
                if (artikel.istBehaelter && artikel.rfidUid != null
                        && !artikel.rfidUid.isEmpty()) {
                    namen.put(artikel.rfidUid, artikel.name);
                }
            }
        }
        if (!namen.equals(behaelterNamen)) {
            behaelterNamen = namen;
            notifyDataSetChanged();
        }
    }

    private static final DiffUtil.ItemCallback<Artikel> DIFF = new DiffUtil.ItemCallback<Artikel>() {
        @Override
        public boolean areItemsTheSame(@NonNull Artikel a, @NonNull Artikel b) {
            return a.id == b.id;
        }

        @Override
        public boolean areContentsTheSame(@NonNull Artikel a, @NonNull Artikel b) {
            return a.gleichAnzeige(b);
        }
    };

    public void setAuswahlModus(boolean an) {
        auswahlModus = an;
        if (!an) {
            ausgewaehlt.clear();
        }
        notifyDataSetChanged();
    }

    public boolean istAuswahlModus() {
        return auswahlModus;
    }

    public void umschalten(Artikel artikel) {
        if (!ausgewaehlt.remove(artikel.id)) {
            ausgewaehlt.add(artikel.id);
        }
        notifyDataSetChanged();
    }

    public Set<Long> getAusgewaehlt() {
        return ausgewaehlt;
    }

    @NonNull
    @Override
    public ArtikelHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ArtikelHolder(ItemArtikelBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ArtikelHolder holder, int position) {
        holder.bind(getItem(position), listener, auswahlModus,
                ausgewaehlt.contains(getItem(position).id), behaelterNamen);
    }

    static class ArtikelHolder extends RecyclerView.ViewHolder {

        /** Die gewoehnliche Schriftfarbe der Zahl - 0 heisst: noch unbekannt. */
        private int mengeFarbe;
        private int gesamtFarbe;

        private final ItemArtikelBinding binding;

        ArtikelHolder(ItemArtikelBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        /**
         * Gross steht, was man greift - Packungen, wenn es welche gibt, sonst
         * Stueck. Bei einer Verpackungseinheit darunter klein die Einzelteile;
         * die Packungszahl allein sagt ja nicht, wie viele noch da sind.
         */
        private void mengeZeigen(Context context, Artikel artikel) {
            int gesamt = Packungen.gesamt(artikel);
            boolean verpackung = artikel.istVerpackung && artikel.packungsGroesse > 0;
            boolean nachkaufen = artikel.istNachzukaufen();
            // Einzelstuecke sind der Normalfall und brauchen keine Zahl -
            // ausser, es wird knapp.
            boolean zeigen = verpackung || artikel.menge != 1 || nachkaufen;
            binding.gruppeMenge.setVisibility(zeigen ? View.VISIBLE : View.GONE);
            if (!zeigen) {
                return;
            }
            if (mengeFarbe == 0) {
                mengeFarbe = binding.textMenge.getCurrentTextColor();
                gesamtFarbe = binding.textMengeGesamt.getCurrentTextColor();
            }
            int orange = ContextCompat.getColor(context, R.color.status_nachkaufen);
            binding.textMenge.setText(String.valueOf(verpackung ? artikel.menge : gesamt));
            binding.textMenge.setTextColor(gesamt == 0
                    ? ContextCompat.getColor(context, R.color.status_fehlt)
                    : nachkaufen ? orange : mengeFarbe);
            binding.textMengeEinheit.setText(context.getString(gesamt == 0
                    ? R.string.menge_leer
                    : verpackung ? R.string.menge_packungen : R.string.menge_stueck));

            String darunter = verpackung && gesamt > 0
                    ? context.getString(R.string.menge_gesamt_stueck, gesamt) : null;
            if (nachkaufen && gesamt > 0) {
                darunter = darunter == null ? context.getString(R.string.liste_nachkaufen)
                        : darunter + " · " + context.getString(R.string.liste_nachkaufen);
            }
            binding.textMengeGesamt.setVisibility(darunter == null ? View.GONE : View.VISIBLE);
            binding.textMengeGesamt.setText(darunter);
            binding.textMengeGesamt.setTextColor(nachkaufen ? orange : gesamtFarbe);
        }

        void bind(Artikel artikel, Listener listener, boolean auswahlModus, boolean ausgewaehlt,
                  Map<String, String> behaelterNamen) {
            Context context = binding.getRoot().getContext();
            // Behaelter sind auf einen Blick zu erkennen - sie sind ja keine
            // Gegenstaende, sondern Orte.
            binding.textName.setText(artikel.istBehaelter
                    ? context.getString(R.string.behaelter_zeichen, artikel.name) : artikel.name);

            FotoLader.laden(binding.imageFoto, artikel.fotoPfad, artikel.bildUrl, R.drawable.ic_artikel);
            Formatter.statusPlakette(binding.textStatus, artikel.status);
            // Behaelter sind Orte - ohne Status.
            binding.textStatus.setVisibility(artikel.istBehaelter ? View.GONE : View.VISIBLE);

            String zeile = Formatter.zeile(context, artikel,
                    artikel.behaelterKennung == null ? null
                            : behaelterNamen.get(artikel.behaelterKennung));
            binding.textZeile.setVisibility(zeile.isEmpty() ? View.GONE : View.VISIBLE);
            binding.textZeile.setText(zeile);

            mengeZeigen(context, artikel);

            boolean hatKennung = artikel.rfidUid != null && !artikel.rfidUid.isEmpty();
            binding.textKennung.setVisibility(hatKennung ? View.VISIBLE : View.GONE);
            binding.textKennung.setText(artikel.rfidUid);

            // Farbstreifen: vermisste Artikel stechen vor dem Status hervor,
            // dann alles, was nachgekauft werden muss.
            int streifen = artikel.istVermisst() ? R.color.status_vermisst
                    : artikel.istNachzukaufen() && artikel.gesamtStueck() > 0
                    ? R.color.status_nachkaufen : artikel.status.farbeRes;
            binding.viewStreifen.setBackgroundColor(ContextCompat.getColor(context, streifen));

            binding.checkAuswahl.setVisibility(auswahlModus ? View.VISIBLE : View.GONE);
            binding.checkAuswahl.setChecked(ausgewaehlt);
            binding.imageChevron.setVisibility(auswahlModus ? View.GONE : View.VISIBLE);
            binding.getRoot().setChecked(ausgewaehlt);

            binding.getRoot().setOnClickListener(v -> listener.onArtikelClick(artikel));
            binding.getRoot().setOnLongClickListener(v -> {
                listener.onArtikelLongClick(artikel);
                return true;
            });
        }
    }
}
