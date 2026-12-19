package de.tagstock.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import de.tagstock.R;
import de.tagstock.data.Abgleich;
import de.tagstock.data.Abgleichzustand;
import de.tagstock.data.Artikel;
import de.tagstock.data.Repository;
import de.tagstock.databinding.ActivityMainBinding;
import de.tagstock.util.Einstellungen;
import de.tagstock.util.Hintergrund;
import de.tagstock.util.NfcHelper;
import de.tagstock.util.Randabstand;
import de.tagstock.util.ScanResult;

/**
 * Rahmen der App: unten die Bereiche Bestand, Scannen, Hinzufuegen und - im
 * Team - Anfragen, oben Titel, Abgleich und Einstellungen.
 */
public class MainActivity extends AppCompatActivity {

    /** Bildschirme, die gescannte Codes selbst verarbeiten wollen. */
    public interface NfcEmpfaenger {
        void onNfcCode(ScanResult ergebnis);
    }

    private static final String TAG_BESTAND = "bestand";
    private static final String TAG_SCAN = "scan";
    private static final String TAG_NEU = "neu";
    private static final String TAG_ANFRAGEN = "anfragen";

    /** Schnellzugriffe am App-Symbol (res/xml/shortcuts.xml). */
    public static final String AKTION_SCANNEN = "de.tagstock.action.SCANNEN";
    public static final String AKTION_ENTNEHMEN = "de.tagstock.action.ENTNEHMEN";
    public static final String AKTION_NEU = "de.tagstock.action.NEU";
    private static final String AKTION_VORLAGE = "de.tagstock.action.VORLAGE";
    private static final String EXTRA_VORLAGE = "vorlage";

    /** Einmal je Start: alles, was in einem Behaelter liegt, steht dort, wo er steht. */
    private static boolean orteAngeglichen;

    @Nullable
    private Abgleichzustand abgleich;
    private int offeneAenderungen;

    /** Oeffnet den Bereich "Hinzufuegen", gefuellt mit einem Artikel als Vorlage. */
    public static Intent vorlage(Context context, long artikelId) {
        return new Intent(context, MainActivity.class)
                .setAction(AKTION_VORLAGE)
                .putExtra(EXTRA_VORLAGE, artikelId)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    private ActivityMainBinding binding;
    private Repository repository;
    @Nullable
    private NfcEmpfaenger empfaenger;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        Einstellungen.anwenden(this);
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        Randabstand.mitLeiste(binding.getRoot(), binding.bottomNavigation,
                binding.fragmentContainer);
        repository = Repository.getInstance(this);
        if (!orteAngeglichen) {
            orteAngeglichen = true;
            repository.orteAngleichen(null);
        }

        setSupportActionBar(binding.toolbar);

        binding.bottomNavigation.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.tab_bestand) {
                zeige(TAG_BESTAND);
            } else if (id == R.id.tab_scan) {
                zeige(TAG_SCAN);
            } else if (id == R.id.tab_neu) {
                zeige(TAG_NEU);
            } else if (id == R.id.tab_anfragen) {
                zeige(TAG_ANFRAGEN);
            }
            return true;
        });

        if (savedInstanceState == null) {
            zeige(TAG_BESTAND);
            absichtVerarbeiten(getIntent());
        }

        Abgleich.zustand().observe(this, zustand -> {
            abgleich = zustand;
            invalidateOptionsMenu();
        });
        repository.beobachteOffene().observe(this, anzahl -> {
            offeneAenderungen = anzahl == null ? 0 : anzahl;
            invalidateOptionsMenu();
        });
    }

    @Override
    protected void onNewIntent(Intent absicht) {
        super.onNewIntent(absicht);
        absichtVerarbeiten(absicht);
    }

    /** Schnellzugriff am App-Symbol oder "Als Vorlage kopieren". */
    private void absichtVerarbeiten(@Nullable Intent absicht) {
        if (absicht == null || absicht.getAction() == null) {
            return;
        }
        switch (absicht.getAction()) {
            case AKTION_SCANNEN:
                binding.bottomNavigation.setSelectedItemId(R.id.tab_scan);
                break;
            case AKTION_ENTNEHMEN:
                binding.bottomNavigation.setSelectedItemId(R.id.tab_scan);
                getSupportFragmentManager().executePendingTransactions();
                Fragment scan = getSupportFragmentManager().findFragmentByTag(TAG_SCAN);
                if (scan instanceof ScanFragment) {
                    ((ScanFragment) scan).entnehmenStarten();
                }
                break;
            case AKTION_NEU:
                binding.bottomNavigation.setSelectedItemId(R.id.tab_neu);
                break;
            case AKTION_VORLAGE:
                long id = absicht.getLongExtra(EXTRA_VORLAGE, 0L);
                if (id != 0L) {
                    neuAusVorlage(id);
                }
                break;
            default:
                return;
        }
        // Nicht noch einmal, etwa nach dem Drehen.
        absicht.setAction(null);
    }

    private void neuAusVorlage(long artikelId) {
        binding.bottomNavigation.setSelectedItemId(R.id.tab_neu);
        getSupportFragmentManager().executePendingTransactions();
        repository.ladeArtikel(artikelId, artikel -> {
            Fragment form = getSupportFragmentManager().findFragmentByTag(TAG_NEU);
            if (artikel != null && form instanceof ArtikelFormFragment) {
                ((ArtikelFormFragment) form).vorlageUebernehmen(artikel);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        titelAktualisieren();
        anfragenReiter();
        NfcHelper.enableReader(this, tag -> {
            ScanResult ergebnis = NfcHelper.read(tag);
            runOnUiThread(() -> nfcVerarbeiten(ergebnis));
        });
    }

    @Override
    protected void onPause() {
        NfcHelper.disableReader(this);
        super.onPause();
    }

    /** Der Scan-Bereich meldet sich an, solange er sichtbar ist. */
    public void setNfcEmpfaenger(@Nullable NfcEmpfaenger neuerEmpfaenger) {
        this.empfaenger = neuerEmpfaenger;
    }

    private void nfcVerarbeiten(ScanResult ergebnis) {
        if (empfaenger != null) {
            empfaenger.onNfcCode(ergebnis);
            return;
        }
        Toast.makeText(this, getString(R.string.nfc_tag_gelesen, ergebnis.code),
                Toast.LENGTH_SHORT).show();
        codeOeffnen(ergebnis);
    }

    /** Sucht den Artikel zum Code und oeffnet ihn - oder bietet das Anlegen an. */
    public void codeOeffnen(ScanResult ergebnis) {
        repository.findeNachKennung(ergebnis.werte(), treffer -> {
            if (treffer != null) {
                startActivity(ArtikelDetailActivity.intent(this, treffer.id));
                return;
            }
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.treffer_nicht_gefunden_titel)
                    .setMessage(getString(R.string.treffer_nicht_gefunden_text, ergebnis.code))
                    .setNegativeButton(R.string.action_cancel, null)
                    .setPositiveButton(R.string.treffer_anlegen, (dialog, welcher) ->
                            neuMitKennung(ergebnis.code))
                    .show();
        });
    }

    /** Wechselt auf den Bereich "Hinzufuegen" und traegt die Kennung ein. */
    public void neuMitKennung(String kennung) {
        binding.bottomNavigation.setSelectedItemId(R.id.tab_neu);
        Fragment fragment = getSupportFragmentManager().findFragmentByTag(TAG_NEU);
        if (fragment instanceof ArtikelFormFragment) {
            ((ArtikelFormFragment) fragment).kennungSetzen(kennung);
        }
    }

    /** Springt zurueck in den Bestand, etwa nach dem Anlegen. */
    public void zeigeBestand() {
        binding.bottomNavigation.setSelectedItemId(R.id.tab_bestand);
    }

    private void zeige(String tag) {
        FragmentTransaction transaktion = getSupportFragmentManager().beginTransaction();
        for (Fragment vorhanden : getSupportFragmentManager().getFragments()) {
            transaktion.hide(vorhanden);
        }
        Fragment ziel = getSupportFragmentManager().findFragmentByTag(tag);
        if (ziel == null) {
            ziel = erzeuge(tag);
            transaktion.add(R.id.fragmentContainer, ziel, tag);
        } else {
            transaktion.show(ziel);
        }
        transaktion.commit();
        titelAktualisieren();
    }

    private Fragment erzeuge(String tag) {
        switch (tag) {
            case TAG_SCAN:
                return new ScanFragment();
            case TAG_NEU:
                return ArtikelFormFragment.neu();
            case TAG_ANFRAGEN:
                return new AnfragenFragment();
            default:
                return new BestandFragment();
        }
    }

    private void titelAktualisieren() {
        if (getSupportActionBar() == null) {
            return;
        }
        getSupportActionBar().setTitle(R.string.app_name);
        String team = Einstellungen.teamName(this);
        getSupportActionBar().setSubtitle(
                Einstellungen.serverAktiv(this) && !team.isEmpty() ? team : null);
    }

    // ---------------------------------------------------------------- Anfragen

    /**
     * Anfragen gibt es nur im Team - ohne Server ist der Reiter weg. Mit Server
     * steht daran, wie viele noch offen sind.
     */
    private void anfragenReiter() {
        boolean imTeam = Einstellungen.serverAktiv(this) && Einstellungen.teamId(this) != null;
        MenuItem reiter = binding.bottomNavigation.getMenu().findItem(R.id.tab_anfragen);
        reiter.setVisible(imTeam);
        if (!imTeam) {
            binding.bottomNavigation.removeBadge(R.id.tab_anfragen);
            if (binding.bottomNavigation.getSelectedItemId() == R.id.tab_anfragen) {
                binding.bottomNavigation.setSelectedItemId(R.id.tab_bestand);
            }
            return;
        }
        String url = Einstellungen.serverUrl(this);
        String token = Einstellungen.token(this);
        String team = Einstellungen.teamId(this);
        Hintergrund.starte(() -> {
            org.json.JSONArray liste = new de.tagstock.util.ServerClient(url, token).anfragen(team);
            int offen = 0;
            for (int i = 0; i < liste.length(); i++) {
                org.json.JSONObject anfrage = liste.optJSONObject(i);
                if (anfrage != null && "offen".equals(anfrage.optString("status", "offen"))) {
                    offen++;
                }
            }
            return offen;
        }, offen -> {
            if (isFinishing()) {
                return;
            }
            if (offen > 0) {
                binding.bottomNavigation.getOrCreateBadge(R.id.tab_anfragen).setNumber(offen);
            } else {
                binding.bottomNavigation.removeBadge(R.id.tab_anfragen);
            }
        }, fehler -> {
            // Ohne Verbindung bleibt die Zahl, wie sie war.
        });
    }

    // ---------------------------------------------------------------- Abgleich

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_main, menu);
        return true;
    }

    /**
     * Die Wolke oben: Haken, wenn alles beim Server ist; Pfeil nach oben, wenn
     * noch etwas wartet; Kreisel, waehrend es laeuft; durchgestrichen, wenn der
     * Server nicht zu erreichen ist.
     */
    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        MenuItem wolke = menu.findItem(R.id.action_abgleich);
        boolean mitServer = Einstellungen.serverAktiv(this) && Einstellungen.teamId(this) != null;
        wolke.setVisible(mitServer);
        if (mitServer) {
            int symbol;
            int titel;
            // Der Dauerabgleich laeuft alle 30 Sekunden kurz an - der Kreisel
            // kommt nur, wenn dabei wirklich etwas hochgeht, sonst flackert es.
            if (abgleich != null && abgleich.laeuft && offeneAenderungen > 0) {
                symbol = R.drawable.ic_wolke_sync;
                titel = R.string.abgleich_laeuft;
            } else if (abgleich != null && abgleich.fehler != null) {
                symbol = R.drawable.ic_wolke_aus;
                titel = R.string.abgleich_fehler;
            } else if (offeneAenderungen > 0) {
                symbol = R.drawable.ic_wolke_hoch;
                titel = R.string.abgleich_wartet;
            } else {
                symbol = R.drawable.ic_wolke_ok;
                titel = R.string.abgleich_aktuell;
            }
            wolke.setIcon(symbol);
            wolke.setTitle(titel);
        }
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_einstellungen) {
            startActivity(new Intent(this, EinstellungenActivity.class));
            return true;
        }
        if (item.getItemId() == R.id.action_abgleich) {
            abgleichZeigen();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void abgleichZeigen() {
        StringBuilder text = new StringBuilder();
        if (abgleich != null && abgleich.laeuft) {
            text.append(getString(R.string.abgleich_laeuft));
        } else if (abgleich != null && abgleich.fehler != null) {
            text.append(getString(abgleich.unerreichbar
                    ? R.string.abgleich_unerreichbar : R.string.abgleich_fehler_text,
                    abgleich.fehler));
        } else {
            text.append(getString(offeneAenderungen > 0
                    ? R.string.abgleich_wartet : R.string.abgleich_aktuell));
        }
        if (abgleich != null && abgleich.letzterErfolg > 0) {
            text.append("\n\n").append(getString(R.string.abgleich_zuletzt,
                    DateUtils.getRelativeTimeSpanString(abgleich.letzterErfolg,
                            System.currentTimeMillis(), DateUtils.SECOND_IN_MILLIS)));
        }
        if (offeneAenderungen > 0) {
            text.append("\n").append(getResources().getQuantityString(
                    R.plurals.abgleich_offen, offeneAenderungen, offeneAenderungen));
        }
        text.append("\n\n").append(getString(R.string.abgleich_von_selbst));
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.abgleich_titel)
                .setMessage(text)
                .setNegativeButton(R.string.action_schliessen, null)
                .setPositiveButton(R.string.abgleich_jetzt, (dialog, welcher) ->
                        Abgleich.ausfuehren(this, ergebnis -> Toast.makeText(this,
                                ergebnis.erfolgreich()
                                        ? getString(R.string.sync_fertig, ergebnis.hochgeladen,
                                        ergebnis.uebernommen)
                                        : String.valueOf(ergebnis.fehler),
                                Toast.LENGTH_SHORT).show()))
                .show();
    }
}
