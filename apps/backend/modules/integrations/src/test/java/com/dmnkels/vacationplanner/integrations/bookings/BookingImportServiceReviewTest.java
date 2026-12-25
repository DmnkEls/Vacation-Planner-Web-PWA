package com.dmnkels.vacationplanner.integrations.bookings;

import com.dmnkels.vacationplanner.common.domain.BookingImports;
import com.dmnkels.vacationplanner.common.error.NotFoundException;
import com.dmnkels.vacationplanner.common.domain.TripFact;
import com.dmnkels.vacationplanner.common.domain.TripFacts;
import com.dmnkels.vacationplanner.common.events.EventBus;
import com.dmnkels.vacationplanner.common.security.TripAccess;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Erst prüfen, dann eintragen: Das Auslesen legt nichts an, {@code enter} trägt die korrigierten Angaben ein. */
class BookingImportServiceReviewTest {

    private static final Instant NOW = Instant.parse("2026-12-23T10:00:00Z");
    private static final UUID USER = UUID.randomUUID();
    private static final UUID TRIP = UUID.randomUUID();
    private static final UUID IMPORT = UUID.randomUUID();
    private static final LocalDate DAY = LocalDate.of(2027, 5, 14);
    private static final String TEXT = "Buchungscode H8LB3C HB 4410 14.05.2027 DUS PMI 06:15 08:35";

    private final BookingImportRepository repository = mock(BookingImportRepository.class);
    private final BookingText texts = mock(BookingText.class);
    private final BookingReader reader = mock(BookingReader.class);
    private final BookingImports.Routes routes = mock(BookingImports.Routes.class);
    private final TripAccess access = mock(TripAccess.class);
    private final TripFacts trips = mock(TripFacts.class);
    private final EventBus events = mock(EventBus.class);
    private final TransactionTemplate tx = mock(TransactionTemplate.class);
    private final ObjectMapper json = JsonMapper.builder().build();
    private BookingImportService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ObjectProvider<BookingImports.Routes> routeProvider = mock(ObjectProvider.class);
        when(routeProvider.getIfAvailable()).thenReturn(routes);
        for (String code : List.of("DUS", "PMI")) {
            when(routes.airport(code)).thenReturn(Optional.of(new BookingImports.AirportFact(code, code, "Stadt " + code, "XX", null, null)));
        }
        when(routes.add(any(), any())).thenReturn(UUID.randomUUID());
        when(trips.factOfOrDefault(TRIP)).thenReturn(new TripFact("EUR", null, null));
        doAnswer(i -> {
            i.<Consumer<Object>>getArgument(0).accept(null);
            return null;
        }).when(tx).executeWithoutResult(any());
        service = new BookingImportService(repository, texts, reader, routeProvider, mock(ObjectProvider.class), mock(ObjectProvider.class),
                access, trips, null, null, events, null, tx, json, Clock.fixed(NOW, ZoneId.of("Europe/Berlin")), false);
    }

    private static BookingDraft draft(LocalTime arrival) {
        return new BookingDraft(List.of(new BookingDraft.Flight("HB 4410", "DUS", "PMI", DAY, LocalTime.of(6, 15), null, arrival)),
                null, null, null, "H8LB3C");
    }

    private BookingImportRepository.Job job(String status, BookingDraft draft) {
        return new BookingImportRepository.Job(IMPORT, USER, TRIP, status, "Reiseplan.pdf", "application/pdf", null, TEXT, "PDF",
                draft == null ? null : json.writeValueAsString(draft), null, null, NOW, NOW);
    }

    @Test
    void auslesenLegtNichtsAnUndBittetUmPruefung() throws Exception {
        when(texts.extract(any(), any(), any(), any())).thenReturn(new BookingText.Extracted(TEXT, "PDF"));
        when(reader.read(anyString(), any(), any())).thenReturn(Optional.of(draft(LocalTime.of(8, 35))));

        service.process(job("QUEUED", null));

        verify(repository).finish(eq(IMPORT), eq(TRIP), eq("NEEDS_REVIEW"), eq(TEXT), eq("PDF"), anyString(), isNull(), isNull(), any());
        verify(routes, never()).add(any(), any());
        ArgumentCaptor<BookingImportFinished> event = ArgumentCaptor.forClass(BookingImportFinished.class);
        verify(events).publish(event.capture());
        assertThat(event.getValue().toString()).contains("/import/" + IMPORT).contains("Buchung prüfen");
    }

    @Test
    void zeigtEntwurfMitHinweisenUndOrtsnamen() {
        when(repository.find(IMPORT)).thenReturn(Optional.of(job("NEEDS_CONFIRMATION", draft(LocalTime.of(1, 35)))));

        BookingImportService.BookingDraftView view = service.draft(USER, IMPORT);

        assertThat(view.text()).isEqualTo(TEXT);
        assertThat(view.airports()).containsEntry("DUS", "Stadt DUS");
        assertThat(view.draft().flights().get(0).arrivalDate()).isEqualTo(DAY.plusDays(1));
        assertThat(view.hints()).extracting(BookingImportService.DraftHint::field).containsExactly("flights.0.arrivalDate");
    }

    @Test
    void traegtDieKorrigiertenAngabenEin() {
        when(repository.find(IMPORT)).thenReturn(Optional.of(job("NEEDS_REVIEW", draft(LocalTime.of(8, 53)))));

        service.enter(USER, IMPORT, new BookingImportService.EnterRequest(TRIP, draft(LocalTime.of(8, 35))));

        ArgumentCaptor<BookingImports.ImportedRoute> route = ArgumentCaptor.forClass(BookingImports.ImportedRoute.class);
        verify(access).requireEdit(TRIP, USER);
        verify(routes).add(eq(TRIP), route.capture());
        assertThat(route.getValue().arrivalAt().toLocalTime()).isEqualTo(LocalTime.of(8, 35));
        verify(repository).finish(eq(IMPORT), eq(TRIP), eq("DONE"), any(), any(), any(), any(), isNull(), any());
    }

    @Test
    void unpassendeZeitenUndDoppeltesLassenDenImportStehen() {
        when(repository.find(IMPORT)).thenReturn(Optional.of(job("NEEDS_REVIEW", draft(LocalTime.of(8, 35)))));
        BookingDraft wrong = new BookingDraft(List.of(new BookingDraft.Flight("HB 4410", "DUS", "PMI", DAY, LocalTime.of(6, 15),
                DAY.minusDays(1), LocalTime.of(8, 35))), null, null, null, null);

        assertThatThrownBy(() -> service.enter(USER, IMPORT, new BookingImportService.EnterRequest(TRIP, wrong)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("passen nicht zusammen");
        when(routes.has(any(), any(), any())).thenReturn(true);
        assertThatThrownBy(() -> service.enter(USER, IMPORT, new BookingImportService.EnterRequest(TRIP, draft(LocalTime.of(8, 35)))))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("schon eingetragen");

        verify(routes, never()).add(any(), any());
        verify(repository, never()).finish(any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void fremdeUndErledigteImporteSindTabu() {
        when(repository.find(IMPORT)).thenReturn(Optional.of(job("DONE", draft(LocalTime.of(8, 35)))));

        assertThatThrownBy(() -> service.draft(UUID.randomUUID(), IMPORT)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.discard(USER, IMPORT)).isInstanceOf(IllegalStateException.class);
        verify(repository, never()).delete(any());
    }

    @Test
    void verwerfenLoeschtDenAuftrag() {
        when(repository.find(IMPORT)).thenReturn(Optional.of(job("NEEDS_REVIEW", draft(LocalTime.of(8, 35)))));

        service.discard(USER, IMPORT);

        verify(repository).delete(IMPORT);
    }

    @Test
    void nenntWasErkanntWurde() {
        assertThat(BookingImportService.recognized(draft(LocalTime.of(8, 35)))).isEqualTo("1 Flug");
    }
}
