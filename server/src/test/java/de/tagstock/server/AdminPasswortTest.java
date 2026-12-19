package de.tagstock.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.File;
import java.nio.charset.StandardCharsets;

/**
 * Admin werden mit dem Admin-Passwort - gleich bei der Registrierung oder
 * spaeter mit einem bestehenden Konto. Falsch geratene Passwoerter sperren
 * die Adresse nach fuenf Versuchen.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:sqlite:build/tmp/admin-test.db",
        "tagstock.app-holen=false",
        "tagstock.update-pruefen=false",
        "tagstock.registrierungs-code=NurMitCode",
        "tagstock.admin-passwort=Probe-Passwort"})
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AdminPasswortTest {

    private static final String RICHTIG = "Probe-Passwort";

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper mapper = new ObjectMapper();

    private static String ersterToken;
    private static String normalToken;
    private static String lagerVonNormal;

    @BeforeAll
    static void datenbankLeeren() {
        File datei = new File("build/tmp/admin-test.db");
        if (datei.exists() && !datei.delete()) {
            throw new IllegalStateException("Testdatenbank nicht loeschbar");
        }
        //noinspection ResultOfMethodCallIgnored
        datei.getParentFile().mkdirs();
    }

    @Test
    @Order(1)
    void derServerSagtNurOb() throws Exception {
        JsonNode status = senden(get("/api/v1/status"), 200);
        assertTrue(status.get("adminPerPasswort").asBoolean());
        assertFalse(status.toString().contains(RICHTIG), "Passwort im Status: " + status);
    }

    @Test
    @Order(2)
    void registrierenMitAdminPasswort() throws Exception {
        ersterToken = registrieren("erste@test.de", null, null, 200).get("token").asText();

        // Ohne Code geht es nach dem ersten Konto nicht mehr ...
        registrieren("ohne@test.de", null, null, 403);
        // ... mit Code schon, aber nur als gewoehnliches Konto.
        JsonNode normal = registrieren("normal@test.de", "NurMitCode", null, 200);
        normalToken = normal.get("token").asText();
        assertFalse(normal.get("benutzer").get("verwalter").asBoolean());

        // Ein falsches Admin-Passwort legt gar kein Konto an.
        registrieren("chefin@test.de", null, "falsch", 403);
        // Das richtige ersetzt den Code und macht zum Admin.
        JsonNode chefin = registrieren("chefin@test.de", null, RICHTIG, 200);
        assertTrue(chefin.get("benutzer").get("verwalter").asBoolean(), "Antwort: " + chefin);
        senden(mit(get("/api/v1/verwaltung/teams"), chefin.get("token").asText()), 200);
    }

    @Test
    @Order(3)
    void bestehendesKontoWirdAdmin() throws Exception {
        // Das gewoehnliche Konto hat ein eigenes Lager und ist woanders nur Mitglied.
        lagerVonNormal = senden(mit(post("/api/v1/teams"), normalToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Werkstatt\"}"), 200).get("id").asText();
        String fremdesLager = senden(mit(post("/api/v1/teams"), ersterToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Keller\"}"), 200).get("id").asText();
        String code = senden(mit(post("/api/v1/teams/" + fremdesLager + "/einladung"),
                ersterToken).contentType(MediaType.APPLICATION_JSON)
                .content("{\"rolle\":\"mitglied\"}"), 200).get("code").asText();
        senden(mit(post("/api/v1/teams/beitreten"), normalToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + code + "\"}"), 200);
        senden(mit(post("/api/v1/teams/" + fremdesLager + "/artikel"), normalToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Leiter\"}"), 403);
        senden(mit(get("/api/v1/verwaltung/teams"), normalToken), 403);

        adminWerden(normalToken, "falsch", "10.0.0.2", 403);
        JsonNode antwort = adminWerden(normalToken, RICHTIG, "10.0.0.2", 200);
        assertTrue(antwort.get("benutzer").get("verwalter").asBoolean());

        // Jetzt darf es alles - auch dort, wo es nur Mitglied ist.
        senden(mit(get("/api/v1/verwaltung/teams"), normalToken), 200);
        senden(mit(post("/api/v1/teams/" + fremdesLager + "/artikel"), normalToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Leiter\"}"), 200);
        JsonNode ich = senden(mit(get("/api/v1/ich"), normalToken), 200);
        assertTrue(ich.get("benutzer").get("verwalter").asBoolean());
    }

    @Test
    @Order(4)
    void nachFuenfFehlversuchenIstErstmalSchluss() throws Exception {
        String token = registrieren("rater@test.de", "NurMitCode", null, 200)
                .get("token").asText();
        for (int i = 0; i < 5; i++) {
            adminWerden(token, "rate-" + i, "10.0.0.66", 403);
        }
        // Gesperrt - selbst das richtige Passwort hilft jetzt nicht.
        JsonNode gesperrt = adminWerden(token, RICHTIG, "10.0.0.66", 429);
        assertTrue(gesperrt.get("fehler").asText().contains("Minuten"), "Antwort: " + gesperrt);
        // Andere Adressen sind davon nicht betroffen.
        adminWerden(token, RICHTIG, "10.0.0.67", 200);
    }

    // ----------------------------------------------------------- Hilfsmittel

    private JsonNode registrieren(String email, String code, String adminPasswort, int erwartet)
            throws Exception {
        String koerper = "{\"email\":\"" + email + "\",\"name\":\"Test\","
                + "\"passwort\":\"geheim1234\""
                + (code == null ? "" : ",\"code\":\"" + code + "\"")
                + (adminPasswort == null ? "" : ",\"adminPasswort\":\"" + adminPasswort + "\"")
                + "}";
        return senden(post("/api/v1/auth/registrieren").contentType(MediaType.APPLICATION_JSON)
                .content(koerper), erwartet);
    }

    private JsonNode adminWerden(String token, String passwort, String adresse, int erwartet)
            throws Exception {
        return senden(mit(post("/api/v1/ich/admin"), token)
                .with(anfrage -> {
                    anfrage.setRemoteAddr(adresse);
                    return anfrage;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"adminPasswort\":\"" + passwort + "\"}"), erwartet);
    }

    private JsonNode senden(MockHttpServletRequestBuilder anfrage, int erwartet) throws Exception {
        MvcResult ergebnis = mockMvc.perform(anfrage).andReturn();
        String inhalt = new String(ergebnis.getResponse().getContentAsByteArray(),
                StandardCharsets.UTF_8);
        assertEquals(erwartet, ergebnis.getResponse().getStatus(), "Antwort: " + inhalt);
        return inhalt.isEmpty() ? mapper.createObjectNode() : mapper.readTree(inhalt);
    }

    private MockHttpServletRequestBuilder mit(MockHttpServletRequestBuilder anfrage, String token) {
        return anfrage.header("Authorization", "Bearer " + token);
    }
}
