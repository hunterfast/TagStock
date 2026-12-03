package de.tagstock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import de.tagstock.data.Artikel;
import de.tagstock.ui.Ortsbaum;

/** Der Bestand nach Orten: Standort, Lagerort, Behaelter, Inhalt. */
public class OrtsbaumTest {

    private long naechsteId = 1;

    private Artikel artikel(String name, String standort, String lagerort) {
        Artikel a = new Artikel();
        a.id = naechsteId++;
        a.name = name;
        a.standort = standort;
        a.lagerort = lagerort;
        return a;
    }

    private Artikel box(String name, String kennung, String standort, String lagerort) {
        Artikel a = artikel(name, standort, lagerort);
        a.istBehaelter = true;
        a.rfidUid = kennung;
        return a;
    }

    private List<String> namen(List<Ortsbaum.Knoten> knoten) {
        List<String> namen = new ArrayList<>();
        for (Ortsbaum.Knoten k : knoten) {
            namen.add(k.tiefe + ":" + k.name);
        }
        return namen;
    }

    @Test
    public void standortLagerortBehaelterInhalt() {
        Artikel box = box("IKEA-Box", "BOX-03", "Werkstatt", "Regal A");
        Artikel shelly = artikel("Shelly 1 Gen4", "Keller", null);  // Box weiss es besser
        shelly.behaelterKennung = "BOX-03";
        Artikel wago = artikel("WAGO 221-413", "Werkstatt", "Regal A");
        wago.behaelterKennung = "BOX-03";
        Artikel kabel = artikel("Patchkabel", "Werkstatt ", "Regal B");
        Artikel leiter = artikel("Leiter", "Garage", null);
        Artikel ohne = artikel("Zollstock", null, null);

        List<Ortsbaum.Knoten> baum = Ortsbaum.bauen(
                Arrays.asList(shelly, kabel, ohne, wago, leiter, box), "Ohne Standort");

        // Alles offen: so sieht man den ganzen Weg.
        List<Ortsbaum.Knoten> alle = Ortsbaum.sichtbar(baum, Ortsbaum.alleAufklappbaren(baum));
        assertEquals(Arrays.asList(
                "0:Garage", "1:Leiter",
                "0:Werkstatt",
                "1:Regal A", "2:IKEA-Box", "3:Shelly 1 Gen4", "3:WAGO 221-413",
                "1:Regal B", "2:Patchkabel",
                "0:Ohne Standort", "1:Zollstock"), namen(alle));

        // Gezaehlt werden Gegenstaende, der Behaelter selbst nicht.
        Ortsbaum.Knoten werkstatt = baum.get(1);
        assertEquals(3, werkstatt.anzahl);
        assertEquals(2, werkstatt.kinder.get(0).kinder.get(0).anzahl);
        assertSame(box, werkstatt.kinder.get(0).kinder.get(0).artikel);
    }

    @Test
    public void zugeklapptSiehtManNurDieOrte() {
        Artikel box = box("Kiste", "K1", "Keller", null);
        Artikel drin = artikel("Lampe", null, null);
        drin.behaelterKennung = "K1";

        List<Ortsbaum.Knoten> baum = Ortsbaum.bauen(Arrays.asList(box, drin), "Ohne");
        assertEquals(Collections.singletonList("0:Keller"),
                namen(Ortsbaum.sichtbar(baum, Collections.emptySet())));
        assertEquals(Arrays.asList("0:Keller", "1:Kiste"),
                namen(Ortsbaum.sichtbar(baum, Collections.singleton("o:keller"))));
    }

    @Test
    public void behaelterImKreisGehenNichtVerloren() {
        Artikel a = box("Box A", "A", "Werkstatt", null);
        Artikel b = box("Box B", "B", "Werkstatt", null);
        a.behaelterKennung = "B";
        b.behaelterKennung = "A";
        Artikel unbekannt = artikel("Schraube", "Werkstatt", null);
        unbekannt.behaelterKennung = "GIBT-ES-NICHT";

        List<Ortsbaum.Knoten> baum = Ortsbaum.bauen(Arrays.asList(a, b, unbekannt), "Ohne");
        List<Ortsbaum.Knoten> alle = Ortsbaum.sichtbar(baum, Ortsbaum.alleAufklappbaren(baum));
        assertEquals(Arrays.asList("0:Werkstatt", "1:Box A", "1:Box B", "1:Schraube"),
                namen(alle));
    }
}
