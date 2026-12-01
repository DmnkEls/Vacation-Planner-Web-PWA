package com.dmnkels.vacationplanner.leave.interfaces.rest;

import com.dmnkels.vacationplanner.common.domain.Holiday;
import com.dmnkels.vacationplanner.common.security.CurrentUser;
import com.dmnkels.vacationplanner.leave.application.LeaveService;
import com.dmnkels.vacationplanner.leave.domain.LeaveBlockRecommender;
import com.dmnkels.vacationplanner.leave.domain.LeaveEntry;
import com.dmnkels.vacationplanner.leave.domain.LeaveKind;
import com.dmnkels.vacationplanner.leave.domain.LeaveSettings;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Urlaubstage der angemeldeten Person (#33). Kontingent, Einträge und Empfehlung sind rein persönlich: Die Nutzer-ID
 * kommt immer aus dem Token, nie aus dem Pfad – niemand sieht die Urlaubstage einer anderen Person.
 */
@RestController
@RequestMapping("/api/v1/leave")
public class LeaveController {

    private final LeaveService service;

    public LeaveController(LeaveService service) {
        this.service = service;
    }

    public record LeaveSettingsRequest(Integer allowanceDays, List<Integer> workingDays, String subdivision) {
    }

    public record LeaveSettingsResponse(int year, int allowanceDays, List<Integer> workingDays, String subdivision) {
    }

    public record LeaveEntryRequest(LocalDate date, String kind, String note) {
    }

    public record LeaveEntryResponse(UUID id, LocalDate date, String kind, String note) {
    }

    public record PlannedBlockResponse(UUID tripId, String title, LocalDate startDate, LocalDate endDate,
                                       int leaveDays) {
    }

    public record SummaryResponse(int allowanceDays, int fromTrips, int ownEntries, int plannedTotal, int remaining) {
    }

    public record YearOverviewResponse(int year, LeaveSettingsResponse settings, boolean settingsConfigured,
                                       List<PlannedBlockResponse> trips, List<LeaveEntryResponse> entries,
                                       SummaryResponse summary, boolean holidaysAvailable, String note) {
    }

    public record HolidayResponse(LocalDate date, String name) {
    }

    public record ProposalResponse(LocalDate startDate, LocalDate endDate, int leaveDays, int freeDays,
                                   BigDecimal freeDaysPerLeaveDay, int holidaysUsed, List<HolidayResponse> holidays,
                                   List<LocalDate> bridgeDays, Map<Integer, Integer> leaveDaysByYear) {
    }

    public record RecommendationsResponse(int year, int daysRequested, int blocksRequested,
                                          boolean holidaysAvailable, String note, List<ProposalResponse> proposals) {
    }

    public record PeriodCostResponse(UUID periodId, LocalDate startDate, LocalDate endDate, int leaveDays,
                                     boolean preferred, boolean cheapest) {
    }

    public record TripLeaveCostResponse(UUID tripId, String title, List<PeriodCostResponse> periods,
                                        Integer fixedLeaveDays, List<Integer> workingDays, String subdivision) {
    }

    @GetMapping("/years/{year}")
    public YearOverviewResponse overview(@PathVariable int year, Principal principal) {
        return toResponse(service.overview(CurrentUser.id(principal), year));
    }

    @PutMapping("/years/{year}/settings")
    public LeaveSettingsResponse saveSettings(@PathVariable int year, @RequestBody LeaveSettingsRequest request,
                                              Principal principal) {
        if (request == null) {
            throw new IllegalArgumentException("Request-Body fehlt.");
        }
        return toResponse(service.saveSettings(CurrentUser.id(principal), year, request.allowanceDays(),
                request.workingDays(), request.subdivision()));
    }

    @GetMapping("/years/{year}/entries")
    public List<LeaveEntryResponse> entries(@PathVariable int year, Principal principal) {
        return service.entries(CurrentUser.id(principal), year).stream().map(LeaveController::toResponse).toList();
    }

    @PostMapping("/entries")
    @ResponseStatus(HttpStatus.CREATED)
    public LeaveEntryResponse addEntry(@RequestBody LeaveEntryRequest request, Principal principal) {
        if (request == null) {
            throw new IllegalArgumentException("Request-Body fehlt.");
        }
        LeaveKind kind;
        try {
            kind = LeaveKind.valueOf(String.valueOf(request.kind()));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("kind: LEAVE oder BLOCKED.");
        }
        return toResponse(service.addEntry(CurrentUser.id(principal), request.date(), kind, request.note()));
    }

    @DeleteMapping("/entries/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteEntry(@PathVariable UUID id, Principal principal) {
        service.deleteEntry(CurrentUser.id(principal), id);
    }

    @GetMapping("/years/{year}/recommendations")
    public RecommendationsResponse recommend(@PathVariable int year, @RequestParam(required = false) Integer days,
                                             @RequestParam(required = false) Integer blocks, Principal principal) {
        return toResponse(service.recommend(CurrentUser.id(principal), year, days, blocks));
    }

    /** Urlaubstage einer Reise: je möglichem Zeitraum (#17) und für den festen Zeitraum – für alle mit Blickrecht. */
    @GetMapping("/trips/{tripId}")
    public TripLeaveCostResponse tripLeaveCost(@PathVariable UUID tripId, Principal principal) {
        LeaveService.TripLeaveCost cost = service.tripLeaveCost(CurrentUser.id(principal), tripId);
        List<PeriodCostResponse> periods = cost.periods().stream()
                .map(p -> new PeriodCostResponse(p.periodId(), p.startDate(), p.endDate(), p.leaveDays(), p.preferred(),
                        p.cheapest()))
                .toList();
        return new TripLeaveCostResponse(cost.tripId(), cost.title(), periods, cost.fixedLeaveDays(),
                cost.workingDays(), cost.subdivision());
    }

    private static LeaveSettingsResponse toResponse(LeaveSettings settings) {
        return new LeaveSettingsResponse(settings.year(), settings.allowanceDays(), settings.workingDaysAsIsoNumbers(),
                settings.subdivision());
    }

    private static LeaveEntryResponse toResponse(LeaveEntry entry) {
        return new LeaveEntryResponse(entry.id(), entry.date(), entry.kind().name(), entry.note());
    }

    private static YearOverviewResponse toResponse(LeaveService.YearOverview overview) {
        List<PlannedBlockResponse> trips = overview.trips().stream()
                .map(t -> new PlannedBlockResponse(t.tripId(), t.title(), t.startDate(), t.endDate(), t.leaveDays()))
                .toList();
        LeaveService.Summary s = overview.summary();
        return new YearOverviewResponse(overview.year(), toResponse(overview.settings()), overview.settingsConfigured(),
                trips, overview.entries().stream().map(LeaveController::toResponse).toList(),
                new SummaryResponse(s.allowanceDays(), s.fromTrips(), s.ownEntries(), s.plannedTotal(), s.remaining()),
                overview.holidaysAvailable(), overview.note());
    }

    private static RecommendationsResponse toResponse(LeaveService.Recommendation recommendation) {
        return new RecommendationsResponse(recommendation.year(), recommendation.daysRequested(),
                recommendation.blocksRequested(), recommendation.holidaysAvailable(), recommendation.note(),
                recommendation.proposals().stream().map(LeaveController::toResponse).toList());
    }

    private static ProposalResponse toResponse(LeaveBlockRecommender.Proposal proposal) {
        List<HolidayResponse> holidays = proposal.holidays().stream()
                .map(h -> new HolidayResponse(h.date(), h.name()))
                .toList();
        return new ProposalResponse(proposal.startDate(), proposal.endDate(), proposal.leaveDays(), proposal.freeDays(),
                proposal.freeDaysPerLeaveDay(), proposal.holidaysUsed(), holidays, proposal.bridgeDays(),
                proposal.leaveDaysByYear());
    }
}
