package com.dmnkels.vacationplanner.notifications.application;

import com.dmnkels.vacationplanner.common.security.TripAccess;
import com.dmnkels.vacationplanner.notifications.domain.Notification;
import com.dmnkels.vacationplanner.notifications.domain.PushDeliveryRepository;
import com.dmnkels.vacationplanner.notifications.domain.PushGateway;
import com.dmnkels.vacationplanner.notifications.domain.PushKeyRepository;
import com.dmnkels.vacationplanner.notifications.domain.PushKeys;
import com.dmnkels.vacationplanner.notifications.domain.PushSettingsRepository;
import com.dmnkels.vacationplanner.notifications.domain.PushSubscription;
import com.dmnkels.vacationplanner.notifications.domain.PushSubscriptionRepository;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PushServiceTest {

    private static final JsonMapper JSON = JsonMapper.builder().findAndAddModules().build();
    private static final UUID TRIP = UUID.randomUUID();
    private static final UUID ALICE = UUID.randomUUID();
    private static final UUID BOB = UUID.randomUUID();
    private static final String PHONE = "https://push.example.net/phone";
    private static final String TABLET = "https://push.example.net/tablet";
    private static final String LAPTOP = "https://push.example.net/laptop";

    private final PushSubscriptionRepository subscriptions = mock(PushSubscriptionRepository.class);
    private final PushSettingsRepository settings = mock(PushSettingsRepository.class);
    private final PushDeliveryRepository deliveries = mock(PushDeliveryRepository.class);
    private final PushKeyRepository keys = mock(PushKeyRepository.class);
    private final PushGateway gateway = mock(PushGateway.class);
    private final TripAccess access = mock(TripAccess.class);
    private final PushService service = new PushService(subscriptions, settings, deliveries, keys, gateway, access, 3600);

    private final PushSubscription alicePhone = subscription(ALICE, PHONE);
    private final PushSubscription aliceTablet = subscription(ALICE, TABLET);
    private final PushSubscription bobLaptop = subscription(BOB, LAPTOP);

    @Test
    void eintragGehtAnJedesGeraeetJedesTeilnehmersMitPushAn() {
        when(access.participantIdsOf(TRIP)).thenReturn(List.of(ALICE, BOB));
        when(settings.isEnabled(TRIP, ALICE)).thenReturn(true);
        when(settings.isEnabled(TRIP, BOB)).thenReturn(true);
        when(subscriptions.findByUserId(ALICE)).thenReturn(List.of(alicePhone, aliceTablet));
        when(subscriptions.findByUserId(BOB)).thenReturn(List.of(bobLaptop));
        when(gateway.send(any(), anyString(), anyInt())).thenReturn(sent());
        Notification notification = notification();

        service.deliver(notification);

        String expected = JSON.writeValueAsString(PushService.payloadFor(notification));
        verify(gateway).send(alicePhone, expected, 3600);
        verify(gateway).send(aliceTablet, expected, 3600);
        verify(gateway).send(bobLaptop, expected, 3600);
        verify(deliveries).save(new PushDeliveryRepository.PushDelivery(notification.id(), PHONE, "SENT", 201, "Created"));
        verify(deliveries).save(new PushDeliveryRepository.PushDelivery(notification.id(), TABLET, "SENT", 201, "Created"));
        verify(deliveries).save(new PushDeliveryRepository.PushDelivery(notification.id(), LAPTOP, "SENT", 201, "Created"));
        verify(subscriptions).touchSuccess(eq(PHONE), any());
        verify(subscriptions, never()).deleteByEndpoint(anyString());
    }

    @Test
    void werPushFuerDieReiseAbschaltetBekommtNichts() {
        when(access.participantIdsOf(TRIP)).thenReturn(List.of(ALICE, BOB));
        when(settings.isEnabled(TRIP, ALICE)).thenReturn(true);
        when(settings.isEnabled(TRIP, BOB)).thenReturn(false);
        when(subscriptions.findByUserId(ALICE)).thenReturn(List.of(alicePhone));
        when(gateway.send(any(), anyString(), anyInt())).thenReturn(sent());

        service.deliver(notification());

        verify(gateway).send(eq(alicePhone), anyString(), anyInt());
        verify(subscriptions, never()).findByUserId(BOB);
    }

    @Test
    void einBereitsZugestellterEintragWirdNichtErneutGeschickt() {
        when(access.participantIdsOf(TRIP)).thenReturn(List.of(ALICE));
        when(settings.isEnabled(TRIP, ALICE)).thenReturn(true);
        when(subscriptions.findByUserId(ALICE)).thenReturn(List.of(alicePhone));
        when(deliveries.exists(any(), eq(PHONE))).thenReturn(true);

        service.deliver(notification());

        verify(gateway, never()).send(any(), anyString(), anyInt());
    }

    @Test
    void einGeraetDasDerPushDienstNichtMehrKenntWirdAbgemeldet() {
        when(access.participantIdsOf(TRIP)).thenReturn(List.of(ALICE));
        when(settings.isEnabled(TRIP, ALICE)).thenReturn(true);
        when(subscriptions.findByUserId(ALICE)).thenReturn(List.of(alicePhone));
        when(gateway.send(any(), anyString(), anyInt()))
                .thenReturn(new PushGateway.Result(PushGateway.Status.GONE, 410, "Gone"));

        Notification notification = notification();
        service.deliver(notification);

        verify(subscriptions).deleteByEndpoint(PHONE);
        verify(subscriptions, never()).touchSuccess(anyString(), any());
        verify(deliveries).save(new PushDeliveryRepository.PushDelivery(notification.id(), PHONE, "GONE", 410, "Gone"));
    }

    @Test
    void einFehlerBetrifftNurDasEineGeraet() {
        when(access.participantIdsOf(TRIP)).thenReturn(List.of(ALICE));
        when(settings.isEnabled(TRIP, ALICE)).thenReturn(true);
        when(subscriptions.findByUserId(ALICE)).thenReturn(List.of(alicePhone, aliceTablet));
        when(gateway.send(eq(alicePhone), anyString(), anyInt()))
                .thenReturn(new PushGateway.Result(PushGateway.Status.FAILED, 503, "Service Unavailable"));
        when(gateway.send(eq(aliceTablet), anyString(), anyInt())).thenReturn(sent());

        Notification notification = notification();
        service.deliver(notification);

        verify(deliveries).save(new PushDeliveryRepository.PushDelivery(notification.id(), PHONE, "FAILED", 503, "Service Unavailable"));
        verify(deliveries).save(new PushDeliveryRepository.PushDelivery(notification.id(), TABLET, "SENT", 201, "Created"));
        verify(subscriptions, never()).deleteByEndpoint(anyString());
    }

    @Test
    void einGeraetDessenAbmeldungNebenbeiSchonPassiertIstHaeltDieAnderenNichtAuf() {
        when(access.participantIdsOf(TRIP)).thenReturn(List.of(ALICE));
        when(settings.isEnabled(TRIP, ALICE)).thenReturn(true);
        when(subscriptions.findByUserId(ALICE)).thenReturn(List.of(aliceTablet, alicePhone));
        when(gateway.send(eq(aliceTablet), anyString(), anyInt()))
                .thenReturn(new PushGateway.Result(PushGateway.Status.GONE, 410, "Gone"));
        when(gateway.send(eq(alicePhone), anyString(), anyInt())).thenReturn(sent());
        // der zweite Eintrag derselben Erinnerung hat das Tablet bereits abgemeldet
        doThrow(new IllegalStateException("Anmeldung bereits entfernt")).when(subscriptions).deleteByEndpoint(TABLET);

        Notification notification = notification();
        service.deliver(notification);

        verify(deliveries).save(new PushDeliveryRepository.PushDelivery(notification.id(), TABLET, "GONE", 410, "Gone"));
        verify(deliveries).save(new PushDeliveryRepository.PushDelivery(notification.id(), PHONE, "SENT", 201, "Created"));
        verify(subscriptions).touchSuccess(eq(PHONE), any());
    }

    @Test
    void sindTeilnehmerNichtLesbarGibtEsKeinenVersuch() {
        when(access.participantIdsOf(TRIP)).thenThrow(new IllegalStateException("kaputt"));

        service.deliver(notification());

        verify(gateway, never()).send(any(), anyString(), anyInt());
    }

    @Test
    void payloadFuehrtDenKlickZurFristenlisteDerReise() {
        JsonNode payload = JSON.readTree(JSON.writeValueAsString(PushService.payloadFor(notification())));
        assertThat(payload.get("title").asString()).isEqualTo("In 7 Tagen: Hotel Colombo");
        assertThat(payload.get("body").asString()).isEqualTo("Zahlung „Hotel Colombo“ am 08.03.2027 – 1.200,00 EUR");
        assertThat(payload.get("url").asString()).isEqualTo("/trips/" + TRIP + "/deadlines");
        assertThat(payload.get("tag").asString()).isEqualTo("trip-" + TRIP);
    }

    @Test
    void flugmeldungOeffnetDieStreckenUndErsetztNurFrueherenFlugPush() {
        Notification flight = new Notification(UUID.randomUUID(), UUID.randomUUID(), TRIP, FlightStatusHandler.TYPE,
                "Flug LH 400: 25 Min. später", "Abflug FRA jetzt 11:25 statt 11:00 Uhr.", null, null, null,
                Instant.parse("2026-12-08T09:00:00Z"));

        JsonNode payload = JSON.readTree(JSON.writeValueAsString(PushService.payloadFor(flight)));

        assertThat(payload.get("url").asString()).isEqualTo("/trips/" + TRIP + "/routes");
        assertThat(payload.get("tag").asString()).isEqualTo("flight-" + TRIP);
    }

    @Test
    void anmeldungSpeichertDasGeraetDesNutzers() {
        when(subscriptions.findByEndpoint(PHONE)).thenReturn(java.util.Optional.of(
                new PushSubscription(ALICE, PHONE, key(65), key(16), "Mozilla/5.0 (iPhone)",
                        Instant.parse("2026-11-29T10:00:00Z"), null)));

        PushService.SubscriptionView view = service.register(ALICE, new PushService.RegisterRequest(PHONE,
                new PushService.RegisterRequest.Keys(key(65), key(16)), "Mozilla/5.0 (iPhone)"));

        assertThat(view.endpoint()).isEqualTo(PHONE);
        assertThat(view.userAgent()).isEqualTo("Mozilla/5.0 (iPhone)");
        assertThat(view.lastSuccessAt()).isNull();
        verify(subscriptions).save(any());
    }

    @Test
    void anmeldungMitUngueltigenSchluesselnWirdAbgelehnt() {
        assertThatThrownBy(() -> service.register(ALICE, new PushService.RegisterRequest(PHONE,
                new PushService.RegisterRequest.Keys(key(64), key(16)), null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("p256dh");
        assertThatThrownBy(() -> service.register(ALICE, new PushService.RegisterRequest(PHONE,
                new PushService.RegisterRequest.Keys(key(65), "kein base64!"), null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("auth");
        assertThatThrownBy(() -> service.register(ALICE, new PushService.RegisterRequest("keine url",
                new PushService.RegisterRequest.Keys(key(65), key(16)), null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.register(ALICE, new PushService.RegisterRequest(PHONE, null, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("p256dh");
        verify(subscriptions, never()).save(any());
    }

    @Test
    void abmeldenEntferntNurDasEigeneGeraet() {
        when(subscriptions.findByEndpoint(PHONE)).thenReturn(java.util.Optional.of(bobLaptop));
        service.remove(ALICE, PHONE);
        verify(subscriptions, never()).deleteByEndpoint(anyString());

        when(subscriptions.findByEndpoint(LAPTOP)).thenReturn(java.util.Optional.of(bobLaptop));
        service.remove(BOB, LAPTOP);
        verify(subscriptions).deleteByEndpoint(LAPTOP);
    }

    @Test
    void einstellungJeReisePrueftDieTeilnahme() {
        when(settings.isEnabled(TRIP, ALICE)).thenReturn(true);
        assertThat(service.settings(TRIP, ALICE).enabled()).isTrue();
        assertThat(service.setSettings(TRIP, ALICE, false).enabled()).isFalse();
        verify(access, org.mockito.Mockito.times(2)).requireView(TRIP, ALICE);
        verify(settings).set(TRIP, ALICE, false);
    }

    @Test
    void testnachrichtGehtAnAlleGeraeteUndZaehlt() {
        when(subscriptions.findByUserId(ALICE)).thenReturn(List.of(alicePhone, aliceTablet));
        when(gateway.send(eq(alicePhone), anyString(), anyInt())).thenReturn(sent());
        when(gateway.send(eq(aliceTablet), anyString(), anyInt()))
                .thenReturn(new PushGateway.Result(PushGateway.Status.FAILED, 400, "Bad Request"));

        PushService.TestResult result = service.sendTest(ALICE);

        assertThat(result).isEqualTo(new PushService.TestResult(1, 1));
        verify(gateway).send(eq(alicePhone), contains("\"title\":\"Test-Benachrichtigung\""), eq(60));
        verify(subscriptions).touchSuccess(eq(PHONE), any());
    }

    @Test
    void oeffentlicherSchluesselKommtAusDemSpeicher() {
        when(keys.getOrCreate()).thenReturn(new PushKeys("pub", "priv"));
        assertThat(service.key().publicKey()).isEqualTo("pub");
    }

    private static String contains(String text) {
        return org.mockito.ArgumentMatchers.argThat((String payload) -> payload != null && payload.contains(text));
    }

    private static PushGateway.Result sent() {
        return new PushGateway.Result(PushGateway.Status.SENT, 201, "Created");
    }

    private static String key(int bytes) {
        byte[] out = new byte[bytes];
        for (int i = 0; i < bytes; i++) {
            out[i] = (byte) (i + 1);
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(out);
    }

    private static PushSubscription subscription(UUID user, String endpoint) {
        return new PushSubscription(user, endpoint, key(65), key(16), "Test-Browser",
                Instant.parse("2026-11-29T10:00:00Z"), null);
    }

    private static Notification notification() {
        return new Notification(UUID.randomUUID(), UUID.randomUUID(), TRIP, "DEADLINE_REMINDER",
                "In 7 Tagen: Hotel Colombo", "Zahlung „Hotel Colombo“ am 08.03.2027 – 1.200,00 EUR",
                LocalDate.of(2027, 3, 8), new BigDecimal("1200.00"), "EUR", Instant.parse("2026-11-29T10:15:30Z"));
    }
}
