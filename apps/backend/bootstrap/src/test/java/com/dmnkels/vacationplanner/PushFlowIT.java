package com.dmnkels.vacationplanner;

import com.dmnkels.vacationplanner.deadlines.application.DeadlineReminderService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web Push (#28): Gerät in der App anmelden (Schlüssel der Anwendung holen, Anmeldung speichern, Liste, Abmelden),
 * Push je Reise an- und abschalten, und der eigentliche Zweck – eine fällige Erinnerung (#22) kommt verschlüsselt
 * (RFC 8291) und mit Herkunftsnachweis (RFC 8292) beim Push-Dienst an, auf jedem Gerät jedes Teilnehmers, genau
 * einmal. Der Push-Dienst ist ein HTTP-Stub im Test; ohne Anmeldung gibt es keinen Versuch, ein Gerät, das der
 * Dienst nicht mehr kennt, wird abgemeldet.
 */
@Testcontainers
@SpringBootTest
class PushFlowIT {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:18-alpine")
            .withDatabaseName("vacation")
            .withUsername("vacation")
            .withPassword("vacation");

    static final PushServiceStub pushService = new PushServiceStub();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("app.deadlines.reminder-on-startup", () -> "false");
        registry.add("app.notifications.push.allow-insecure-endpoints", () -> "true");
        registry.add("app.notifications.push.subject", () -> "mailto:admin@example.net");
    }

    @Autowired
    DeadlineReminderService reminders;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    WebApplicationContext ctx;

    @Autowired
    Clock clock;

    private static final ObjectMapper JSON = new ObjectMapper();

    MockMvc mvc;

    private LocalDate today;

    private final UUID owner = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(ctx).apply(springSecurity()).build();
        today = LocalDate.now(clock);
        pushService.reset();
        // Diese Tabellen gehören keinem Test allein (kein Reiseschlüssel): Stand früherer Tests und Läufe stören die Zählungen.
        jdbc.update("DELETE FROM notifications.push_deliveries");
        jdbc.update("DELETE FROM notifications.push_subscriptions");
    }

    /** Schlüssel der Anwendung, Anmeldung, Liste, Abmelden – alles nur für den eigenen Nutzer. */
    @Test
    void geraetAnmeldenAufListenUndAbmelden() throws Exception {
        JsonNode key = json(mvc.perform(get("/api/v1/push/key").with(as(owner))).andExpect(status().isOk()));
        byte[] applicationKey = Base64.getUrlDecoder().decode(key.get("publicKey").asText());
        assertThat(applicationKey).hasSize(65);
        assertThat(applicationKey[0]).isEqualTo((byte) 0x04); // unkomprimierter P-256-Punkt
        // derselbe Schlüssel beim zweiten Aufruf – die Anmeldung der Geräte bleibt sonst ungültig
        assertThat(json(mvc.perform(get("/api/v1/push/key").with(as(owner))).andExpect(status().isOk()))
                .get("publicKey").asText()).isEqualTo(key.get("publicKey").asText());

        Browser phone = Browser.generate();
        String endpoint = pushService.endpoint("phone");
        JsonNode registered = json(mvc.perform(put("/api/v1/push/subscriptions").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registration(endpoint, phone, "Mozilla/5.0 (iPhone)")))
                .andExpect(status().isOk()));
        assertThat(registered.get("endpoint").asText()).isEqualTo(endpoint);
        assertThat(registered.get("userAgent").asText()).isEqualTo("Mozilla/5.0 (iPhone)");
        assertThat(registered.get("lastSuccessAt").isNull()).isTrue();

        // dasselbe Gerät nochmals (etwa nach App-Update): ein Eintrag, kein zweiter
        mvc.perform(put("/api/v1/push/subscriptions").with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                .content(registration(endpoint, phone, "Mozilla/5.0 (iPhone)"))).andExpect(status().isOk());
        assertThat(count("push_subscriptions", null)).isEqualTo(1);

        JsonNode mine = json(mvc.perform(get("/api/v1/push/subscriptions").with(as(owner))).andExpect(status().isOk()));
        assertThat(mine).hasSize(1);
        assertThat(mine.get(0).get("endpoint").asText()).isEqualTo(endpoint);
        UUID other = UUID.randomUUID();
        assertThat(json(mvc.perform(get("/api/v1/push/subscriptions").with(as(other))).andExpect(status().isOk()))).isEmpty();

        // ein fremder Nutzer kann das Gerät nicht abmelden
        mvc.perform(delete("/api/v1/push/subscriptions").with(as(other)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"endpoint\":\"" + endpoint + "\"}")).andExpect(status().isNoContent());
        assertThat(count("push_subscriptions", null)).isEqualTo(1);

        mvc.perform(delete("/api/v1/push/subscriptions").with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"endpoint\":\"" + endpoint + "\"}")).andExpect(status().isNoContent());
        assertThat(count("push_subscriptions", null)).isZero();
        assertThat(json(mvc.perform(get("/api/v1/push/subscriptions").with(as(owner))).andExpect(status().isOk()))).isEmpty();
    }

    /** Ungültige Anmeldungen werden als ProblemDetail (ADR-0011) abgelehnt, ohne etwas zu speichern. */
    @Test
    void ungueltigeAnmeldungWirdAbgelehnt() throws Exception {
        Browser browser = Browser.generate();
        String endpoint = pushService.endpoint("bad");
        String tooShort = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[64]);

        mvc.perform(put("/api/v1/push/subscriptions").with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"endpoint\":\"" + endpoint + "\",\"keys\":{\"p256dh\":\"" + tooShort + "\",\"auth\":\""
                                + browser.auth + "\"}}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("p256dh hat die falsche Länge (65 Byte erwartet)."));
        mvc.perform(put("/api/v1/push/subscriptions").with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content(registration("kein-Endpunkt", browser, null)))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(put("/api/v1/push/subscriptions").with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content(registration(endpoint, browser, null).replace(browser.auth, "$")))
                .andExpect(status().isUnprocessableEntity());

        assertThat(count("push_subscriptions", null)).isZero();
        assertThat(pushService.requests).isEmpty();
    }

    /**
     * Der Kern: eine fällige Erinnerung geht an jedes angemeldete Gerät jedes Teilnehmers – verschlüsselt für das
     * Gerät, mit TTL und VAPID-Nachweis –, genau einmal, auch wenn der Erinnerungslauf wiederholt; wer Push für die
     * Reise abgeschaltet hat, bekommt nichts; ein Gerät, das der Push-Dienst nicht mehr kennt, wird abgemeldet.
     */
    @Test
    void faelligeErinnerungKommtVerschluesseltAufDemGeraetAn() throws Exception {
        String id = createTrip(owner, "Sizilien", today.plusDays(30), today.plusDays(37));
        createItem(owner, id, item("OTHER", "Hotel", "\"estimate\":1500", "\"payments\":[" + payment(today.plusDays(7), "1200") + "]"), 0);
        createItem(owner, id, item("OTHER", "Mietwagen", "\"estimate\":60", "\"payments\":[" + payment(today.plusDays(2), "60") + "]"), 1);
        UUID tripId = UUID.fromString(id);

        Browser phone = Browser.generate();
        String phoneEndpoint = pushService.endpoint("phone");
        register(owner, phoneEndpoint, phone);
        String tabletEndpoint = pushService.endpoint("tablet");
        register(owner, tabletEndpoint, Browser.generate());
        pushService.respond(tabletEndpoint, 410); // der Push-Dienst kennt das Tablet nicht mehr
        UUID viewer = UUID.randomUUID();
        invite(owner, id, viewer, "VIEWER");
        Browser viewerPhone = Browser.generate();
        String viewerEndpoint = pushService.endpoint("viewer-phone");
        register(viewer, viewerEndpoint, viewerPhone);
        UUID stranger = UUID.randomUUID();
        register(stranger, pushService.endpoint("stranger"), Browser.generate()); // gehört nicht zur Reise

        assertThat(reminders.sendDue(today)).isEqualTo(2);

        Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(pushService.posts()).extracting(Request::path).containsExactlyInAnyOrder(
                    "/push/phone", "/push/phone", "/push/tablet", "/push/tablet", "/push/viewer-phone", "/push/viewer-phone");
            assertThat(count("push_subscriptions", null)).isEqualTo(3); // Tablet abgemeldet; Handy, Viewer-Handy und Fremder bleiben
            assertThat(count("push_deliveries", null)).isEqualTo(6); // der Versand hat auch seine Buchhaltung beendet
        });
        assertThat(reminders.sendDue(today)).isZero(); // Buchhaltung des Erinnerungslaufs: kein zweites Mal

        // --- was beim Push-Dienst ankommt ---
        String publicKey = json(mvc.perform(get("/api/v1/push/key").with(as(owner))).andExpect(status().isOk()))
                .get("publicKey").asText();
        Request first = pushService.posts().get(0);
        assertThat(first.method()).isEqualTo("POST");
        assertThat(first.header("TTL")).isEqualTo("86400");
        assertThat(first.header("Content-Encoding")).isEqualTo("aes128gcm");
        assertThat(first.header("Content-Type")).isEqualTo("application/octet-stream");
        assertThat(first.header("Urgency")).isEqualTo("normal");
        assertThat(first.header("Authorization")).startsWith("vapid t=").endsWith(", k=" + publicKey);

        // --- entschlüsselbar nur mit den Schlüsseln des Geräts (RFC 8291, Empfängerseite) ---
        List<JsonNode> decrypted = new ArrayList<>();
        for (Request request : pushService.requests) {
            Browser browser = switch (request.path()) {
                case "/push/phone" -> phone;
                case "/push/viewer-phone" -> viewerPhone;
                default -> null; // das Tablet: sein Schlüsselpaar wurde nirgends aufgehoben
            };
            if (browser == null) {
                Browser fremd = Browser.generate();
                assertThatThrownBy(() -> decrypt(request.body(), fremd)).isInstanceOf(AEADBadTagException.class); // nur das Gerät selbst liest mit
                continue;
            }
            decrypted.add(JSON.readTree(new String(decrypt(request.body(), browser), StandardCharsets.UTF_8)));
        }
        assertThat(decrypted).hasSize(4); // zwei Einträge, je Handy und Viewer-Handy
        assertThat(decrypted).extracting(d -> d.get("title").asText())
                .containsExactlyInAnyOrder("In 7 Tagen: Hotel", "In 2 Tagen: Mietwagen", "In 7 Tagen: Hotel", "In 2 Tagen: Mietwagen");
        assertThat(decrypted).allSatisfy(d -> {
            assertThat(d.get("url").asText()).isEqualTo("/trips/" + id + "/deadlines");
            assertThat(d.get("tag").asText()).isEqualTo("trip-" + id);
        });
        JsonNode inSieben = decrypted.stream().filter(d -> d.get("title").asText().equals("In 7 Tagen: Hotel")).findFirst().orElseThrow();
        assertThat(inSieben.get("body").asText()).isEqualTo("Zahlung „Hotel“ am " + german(today.plusDays(7)) + " – 1.200,00 EUR");

        // --- Buchhaltung: ein Versuch je Eintrag und Gerät, das Tablet ist weg, das Handy hat einen Erfolg vermerkt ---
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications.push_deliveries WHERE status = 'SENT'", Long.class)).isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications.push_deliveries WHERE status = 'GONE' AND response_code = 410",
                Long.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications.push_deliveries WHERE endpoint = ?", Long.class, tabletEndpoint)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications.push_subscriptions WHERE endpoint = ? AND last_success_at IS NOT NULL",
                Long.class, phoneEndpoint)).isEqualTo(1);
        assertThat(count("push_subscriptions", null)).isEqualTo(3); // Handy, Viewer-Handy, Fremder

        // --- Push für diese Reise abschalten: die Erinnerung bleibt im Kanal, kommt aber nicht mehr aufs Gerät ---
        JsonNode settings = json(mvc.perform(get("/api/v1/trips/" + id + "/notifications/settings").with(as(viewer))).andExpect(status().isOk()));
        assertThat(settings.get("enabled").asBoolean()).isTrue();
        mvc.perform(put("/api/v1/trips/" + id + "/notifications/settings").with(as(viewer)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false}")).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        mvc.perform(put("/api/v1/trips/" + id + "/deadlines/settings").with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"daysBefore\":[7,2,3]}")).andExpect(status().isOk());
        createItem(owner, id, item("OTHER", "Ausflug", "\"estimate\":80", "\"payments\":[" + payment(today.plusDays(3), "80") + "]"), 2);
        int before = pushService.requests.size();
        assertThat(reminders.sendDue(today)).isEqualTo(1); // Ausflug in 3 Tagen – die beiden anderen waren schon dran
        Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(count("notifications", tripId)).isEqualTo(3);
            // der Versand läuft nebenbei: das Handy des Organisators war dran, das des Betrachters nicht
            assertThat(pushService.requests).hasSize(before + 1);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications.push_deliveries WHERE endpoint = ?", Long.class,
                    viewerEndpoint)).isEqualTo(2);
            assertThat(count("push_deliveries", null)).isEqualTo(7);
        });
        assertThat(pushService.requests.get(before).path()).isEqualTo("/push/phone");

        // --- ein Fremder ohne Teilnahme sieht die Einstellung nicht ---
        mvc.perform(get("/api/v1/trips/" + id + "/notifications/settings").with(as(UUID.randomUUID()))).andExpect(status().isNotFound());
        mvc.perform(put("/api/v1/trips/" + id + "/notifications/settings").with(as(UUID.randomUUID())).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true}")).andExpect(status().isNotFound());
    }

    /** Ohne Anmeldung gibt es keinen Versuch; die Testnachricht geht an alle Geräte, mit kurzer Haltbarkeit. */
    @Test
    void ohneAnmeldungKeinVersuchUndTestnachrichtMitKurzerHaltbarkeit() throws Exception {
        String id = createTrip(owner, "Rom", today.plusDays(10), today.plusDays(12));
        createItem(owner, id, item("OTHER", "Hotel", "\"estimate\":100", "\"payments\":[" + payment(today.plusDays(7), "100") + "]"), 0);
        String endpoint = pushService.endpoint("late");
        pushService.respond(endpoint, 503); // erst mal aus, damit „ohne Anmeldung“ sauber ist

        assertThat(reminders.sendDue(today)).isEqualTo(1);
        Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(count("notifications", UUID.fromString(id))).isEqualTo(1));
        // negativer Befund: der Versand läuft nebenbei und wäre nach kurzer Zeit sichtbar
        Awaitility.await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(pushService.requests).isEmpty(); // niemand hat ein Gerät angemeldet
            assertThat(count("push_deliveries", null)).isZero();
        });

        register(owner, endpoint, Browser.generate());
        JsonNode test = json(mvc.perform(post("/api/v1/push/test").with(as(owner))).andExpect(status().isOk()));
        assertThat(test.get("sent").asInt()).isZero(); // der Dienst lehnt ab
        assertThat(test.get("failed").asInt()).isEqualTo(1);
        assertThat(pushService.requests).hasSize(1);
        assertThat(pushService.requests.get(0).header("TTL")).isEqualTo("60");
        assertThat(count("push_subscriptions", null)).isEqualTo(1); // 503 ist kein Grund abzumelden

        pushService.respond(endpoint, 201);
        test = json(mvc.perform(post("/api/v1/push/test").with(as(UUID.randomUUID()))).andExpect(status().isOk()));
        assertThat(test.get("sent").asInt()).isZero(); // fremder Nutzer: keine Geräte
        test = json(mvc.perform(post("/api/v1/push/test").with(as(owner))).andExpect(status().isOk()));
        assertThat(test.get("sent").asInt()).isEqualTo(1);
        assertThat(test.get("failed").asInt()).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications.push_subscriptions WHERE endpoint = ? AND last_success_at IS NOT NULL",
                Long.class, endpoint)).isEqualTo(1);
    }

    // --- Helfer ---

    private long count(String table, UUID tripId) {
        String sql = "SELECT count(*) FROM notifications." + table + (tripId == null ? "" : " WHERE trip_id = ?");
        return tripId == null ? jdbc.queryForObject(sql, Long.class) : jdbc.queryForObject(sql, Long.class, tripId);
    }

    private void register(UUID user, String endpoint, Browser browser) throws Exception {
        mvc.perform(put("/api/v1/push/subscriptions").with(as(user)).contentType(MediaType.APPLICATION_JSON)
                        .content(registration(endpoint, browser, "Mozilla/5.0 (Test)")))
                .andExpect(status().isOk());
    }

    private static String registration(String endpoint, Browser browser, String userAgent) {
        return "{\"endpoint\":\"" + endpoint + "\",\"keys\":{\"p256dh\":\"" + browser.p256dh + "\",\"auth\":\"" + browser.auth
                + "\"},\"userAgent\":" + (userAgent == null ? "null" : "\"" + userAgent + "\"") + "}";
    }

    /** Empfängerseite von RFC 8291 (aes128gcm) – unabhängig vom Produktionscode implementiert. */
    static byte[] decrypt(byte[] message, Browser browser) throws Exception {
        ByteBufferView view = new ByteBufferView(message);
        byte[] salt = view.bytes(16);
        long recordSize = view.int32();
        int keyIdLength = view.int8();
        byte[] senderPublic = view.bytes(keyIdLength);
        byte[] ciphertext = view.rest();
        assertThat(recordSize).isEqualTo(4096);
        assertThat(keyIdLength).isEqualTo(65);

        KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(browser.keyPair().getPrivate());
        agreement.doPhase(Browser.publicKey(senderPublic), true);
        byte[] secret = agreement.generateSecret(); // je Provider 32 (x), 33 (0x00 || x) oder 65 (0x04 || x || y)
        byte[] x = secret.length == 65 ? Arrays.copyOfRange(secret, 1, 33)
                : secret.length == 33 ? Arrays.copyOfRange(secret, 1, 33) : secret;

        byte[] uaPublic = Browser.publicBytes(browser.keyPair());
        byte[] ikm = hkdf(Base64.getUrlDecoder().decode(browser.auth()), x,
                concat("WebPush: info".getBytes(StandardCharsets.UTF_8), uaPublic, senderPublic), 32);
        byte[] cek = hkdf(new byte[32], ikm, concat("Content-Encoding: aes128gcm".getBytes(StandardCharsets.UTF_8), new byte[]{0}), 16);
        byte[] nonce = hkdf(new byte[32], ikm, concat("Content-Encoding: nonce".getBytes(StandardCharsets.UTF_8), new byte[]{0}), 12);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(cek, "AES"), new GCMParameterSpec(128, nonce));
        byte[] record = cipher.doFinal(ciphertext);
        int end = record.length - 1;
        while (end >= 0 && record[end] != 0x02) {
            end--; // Padding (vom Sender leer) bis zum Trenner
        }
        assertThat(end).isGreaterThanOrEqualTo(0);
        return Arrays.copyOf(record, end);
    }

    /** HKDF (RFC 5869) mit HMAC-SHA256. */
    private static byte[] hkdf(byte[] salt, byte[] ikm, byte[] info, int length) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(salt, "HmacSHA256"));
        byte[] prk = mac.doFinal(ikm);
        byte[] out = new byte[length];
        byte[] t = new byte[0];
        int offset = 0;
        for (int i = 1; offset < length; i++) {
            mac.init(new SecretKeySpec(prk, "HmacSHA256"));
            mac.update(t);
            mac.update(info);
            mac.update((byte) i);
            t = mac.doFinal();
            int n = Math.min(t.length, length - offset);
            System.arraycopy(t, 0, out, offset, n);
            offset += n;
        }
        return out;
    }

    private static byte[] concat(byte[]... parts) {
        byte[] out = new byte[Arrays.stream(parts).mapToInt(p -> p.length).sum()];
        int offset = 0;
        for (byte[] part : parts) {
            System.arraycopy(part, 0, out, offset, part.length);
            offset += part.length;
        }
        return out;
    }

    /** Schlüssel eines Browsers für eine Anmeldung: P-256-Paar (p256dh) und 16 Byte auth, beides base64url. */
    record Browser(KeyPair keyPair, String p256dh, String auth) {
        private static final ECParameterSpec PARAMS = params();

        static Browser generate() {
            try {
                KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
                generator.initialize(new ECGenParameterSpec("secp256r1"));
                KeyPair pair = generator.generateKeyPair();
                byte[] auth = new byte[16];
                new java.security.SecureRandom().nextBytes(auth);
                return new Browser(pair, base64(publicBytes(pair)), base64(auth));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }

        /** 65 Byte unkompriert: 0x04 || x || y, vorne mit Nullen aufgefüllt. */
        static byte[] publicBytes(KeyPair pair) {
            byte[] x = leftPad(((ECPublicKey) pair.getPublic()).getW().getAffineX().toByteArray(), 32);
            byte[] y = leftPad(((ECPublicKey) pair.getPublic()).getW().getAffineY().toByteArray(), 32);
            byte[] out = new byte[65];
            out[0] = 4;
            System.arraycopy(x, 0, out, 1, 32);
            System.arraycopy(y, 0, out, 33, 32);
            return out;
        }

        static ECPublicKey publicKey(byte[] uncompressed) throws Exception {
            ECPoint w = new ECPoint(new BigInteger(1, Arrays.copyOfRange(uncompressed, 1, 33)),
                    new BigInteger(1, Arrays.copyOfRange(uncompressed, 33, 65)));
            return (ECPublicKey) java.security.KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(w, PARAMS));
        }

        private static byte[] leftPad(byte[] value, int length) {
            byte[] out = new byte[length];
            System.arraycopy(value, Math.max(0, value.length - length), out, Math.max(0, length - value.length),
                    Math.min(length, value.length));
            return out;
        }

        private static ECParameterSpec params() {
            try {
                KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
                generator.initialize(new ECGenParameterSpec("secp256r1"));
                return ((ECPublicKey) generator.generateKeyPair().getPublic()).getParams();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }

        static String base64(byte[] bytes) {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        }
    }

    /** Liest den Kopf einer aes128gcm-Nachricht: salt ‖ rs ‖ idlen ‖ keyid, dann der Rest. */
    private static final class ByteBufferView {
        private final byte[] bytes;
        private int offset;

        ByteBufferView(byte[] bytes) {
            this.bytes = bytes;
        }

        byte[] bytes(int length) {
            byte[] out = Arrays.copyOfRange(bytes, offset, offset + length);
            offset += length;
            return out;
        }

        int int32() {
            int value = (bytes[offset] & 0xFF) << 24 | (bytes[offset + 1] & 0xFF) << 16
                    | (bytes[offset + 2] & 0xFF) << 8 | bytes[offset + 3] & 0xFF;
            offset += 4;
            return value;
        }

        int int8() {
            return bytes[offset++] & 0xFF;
        }

        byte[] rest() {
            return bytes(bytes.length - offset);
        }
    }

    /** Der Push-Dienst als HTTP-Stub: zeichnet jeden Antrag auf, antwortet je Endpunkt mit einem Status (Standard 201). */
    static final class PushServiceStub implements HttpHandler {
        final List<Request> requests = new CopyOnWriteArrayList<>();
        private final Map<String, Integer> statusByPath = new ConcurrentHashMap<>();
        private HttpServer server;

        PushServiceStub() {
            try {
                server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
                server.createContext("/", this);
                server.start();
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        String endpoint(String device) {
            return "http://127.0.0.1:" + server.getAddress().getPort() + "/push/" + device;
        }

        void respond(String endpoint, int status) {
            statusByPath.put(pathOf(endpoint), status);
        }

        void reset() {
            requests.clear();
            statusByPath.clear();
        }

        List<Request> posts() {
            return requests.stream().filter(r -> r.method().equals("POST")).toList();
        }

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            byte[] body = exchange.getRequestBody().readAllBytes();
            Map<String, String> headers = new LinkedHashMap<>();
            exchange.getRequestHeaders().forEach((name, values) -> headers.put(name.toLowerCase(), values.get(0)));
            requests.add(new Request(exchange.getRequestMethod(), exchange.getRequestURI().getPath(), headers, body));
            exchange.sendResponseHeaders(statusByPath.getOrDefault(exchange.getRequestURI().getPath(), 201), -1);
            exchange.close();
        }

        private static String pathOf(String endpoint) {
            return java.net.URI.create(endpoint).getPath();
        }
    }

    record Request(String method, String path, Map<String, String> headers, byte[] body) {
        String header(String name) {
            String value = headers.get(name.toLowerCase());
            if (value == null) {
                throw new AssertionError("Kopf " + name + " fehlt in " + headers.keySet());
            }
            return value;
        }
    }

    private static String german(LocalDate date) {
        return date.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"));
    }

    private JsonNode json(org.springframework.test.web.servlet.ResultActions actions) throws Exception {
        return JSON.readTree(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private static RequestPostProcessor as(UUID user) {
        return jwt().jwt(jwt -> jwt.subject(user.toString()));
    }

    private String createTrip(UUID owner, String title, LocalDate start, LocalDate end) throws Exception {
        String body = "{\"title\":\"%s\",\"destination\":\"Rom\",\"startDate\":\"%s\",\"endDate\":\"%s\",\"currency\":\"EUR\"}"
                .formatted(title, start, end);
        String location = mvc.perform(post("/api/v1/trips").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");
        return location.substring(location.lastIndexOf('/') + 1);
    }

    private void invite(UUID owner, String tripId, UUID user, String role) throws Exception {
        mvc.perform(post("/api/v1/trips/" + tripId + "/participants").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"%s\",\"role\":\"%s\"}".formatted(user, role)))
                .andExpect(status().isCreated());
    }

    private void createItem(UUID owner, String tripId, String body, int position) throws Exception {
        mvc.perform(post("/api/v1/trips/" + tripId + "/budget/items").with(as(owner))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
    }

    private static String payment(LocalDate date, String amount) {
        return "{\"date\":\"%s\",\"amount\":%s}".formatted(date, amount);
    }

    private static String item(String category, String title, String... fields) {
        return "{\"category\":\"%s\",\"title\":\"%s\"%s}".formatted(category, title,
                fields.length == 0 ? "" : "," + String.join(",", fields));
    }

    @AfterAll
    static void stopStub() {
        pushService.server.stop(0);
    }
}
