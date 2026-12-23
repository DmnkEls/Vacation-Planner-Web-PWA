package com.dmnkels.vacationplanner.integrations.interfaces.rest;

import com.dmnkels.vacationplanner.common.security.CurrentUser;
import com.dmnkels.vacationplanner.integrations.bookings.BookingImportService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.Principal;
import java.util.List;
import java.util.UUID;

/**
 * Buchung importieren (#114): Bestätigung hochladen (Datei und/oder Text), Stand der eigenen Importe, Prüfen
 * und Eintragen in eine Reise sowie ältere Einträge „zu prüfen“ einer Reise.
 */
@RestController
@RequestMapping("/api/v1")
public class BookingImportController {

    private final BookingImportService service;

    public BookingImportController(BookingImportService service) {
        this.service = service;
    }

    @PostMapping(path = "/booking-imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public BookingImportService.BookingImportView submit(@RequestPart(name = "file", required = false) MultipartFile file,
                                                  @RequestParam(name = "text", required = false) String text,
                                                  @RequestParam(name = "tripId", required = false) UUID tripId,
                                                  Principal principal) throws IOException {
        return service.submit(CurrentUser.id(principal), tripId, file == null ? null : file.getOriginalFilename(),
                file == null ? null : file.getContentType(), file == null ? null : file.getBytes(), text);
    }

    @GetMapping("/booking-imports")
    public List<BookingImportService.BookingImportView> recent(Principal principal) {
        return service.recent(CurrentUser.id(principal));
    }

    /** Gelesene Buchung mit Beleg-Text und Hinweisen zum Prüfen. */
    @GetMapping("/booking-imports/{importId}/draft")
    public BookingImportService.BookingDraftView draft(@PathVariable UUID importId, Principal principal) {
        return service.draft(CurrentUser.id(principal), importId);
    }

    /** Geprüfte Buchung in die Reise eintragen. */
    @PostMapping("/booking-imports/{importId}/enter")
    public BookingImportService.BookingImportView enter(@PathVariable UUID importId,
                                                        @RequestBody BookingImportService.EnterRequest body, Principal principal) {
        return service.enter(CurrentUser.id(principal), importId, body);
    }

    /** Gelesene Buchung nicht übernehmen. */
    @DeleteMapping("/booking-imports/{importId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void discard(@PathVariable UUID importId, Principal principal) {
        service.discard(CurrentUser.id(principal), importId);
    }

    /** Gescheiterten Import noch einmal auswerten (#190), ohne die Datei erneut hochzuladen. */
    @PostMapping("/booking-imports/{importId}/retry")
    public BookingImportService.BookingImportView retry(@PathVariable UUID importId, Principal principal) {
        return service.retry(CurrentUser.id(principal), importId);
    }

    @GetMapping("/trips/{tripId}/booking-reviews")
    public List<BookingImportService.BookingReviewView> reviews(@PathVariable UUID tripId, Principal principal) {
        return service.reviews(CurrentUser.id(principal), tripId);
    }

    @DeleteMapping("/trips/{tripId}/booking-reviews/{kind}/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirm(@PathVariable UUID tripId, @PathVariable String kind, @PathVariable UUID itemId, Principal principal) {
        service.confirm(CurrentUser.id(principal), tripId, kind, itemId);
    }
}
