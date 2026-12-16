package com.dmnkels.vacationplanner.packing.application;

import com.dmnkels.vacationplanner.common.error.NotFoundException;
import com.dmnkels.vacationplanner.packing.domain.PackingShareLink;
import com.dmnkels.vacationplanner.packing.domain.PackingShareLinkRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * Packliste per Link teilen (#211). Der Link gilt für die ganze Packliste: Wer ihn hat und angemeldet ist, darf
 * lesen, abhaken, hinzufügen und löschen. Widerruf durch den Eigentümer beendet den Zugriff sofort.
 */
@Service
public class PackingShareService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final PackingShareLinkRepository links;

    public PackingShareService(PackingShareLinkRepository links) {
        this.links = links;
    }

    /** Legt einen Link an. Der Klartext wird nur hier zurückgegeben, gespeichert wird der SHA-256-Hash. */
    @Transactional
    public CreatedLink create(UUID tripId, UUID userId) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        PackingShareLink link = new PackingShareLink(UUID.randomUUID(), tripId, userId, Instant.now());
        links.save(link, hash(token));
        return new CreatedLink(link, token);
    }

    @Transactional(readOnly = true)
    public List<PackingShareLink> listActive(UUID tripId) {
        return links.findActiveByTripId(tripId);
    }

    @Transactional
    public void revoke(UUID tripId, UUID linkId) {
        if (!links.revoke(tripId, linkId, Instant.now())) {
            throw new NotFoundException("Link nicht gefunden: " + linkId);
        }
    }

    /** Die Reise zu einem Token. Unbekannte oder widerrufene Tokens bekommen dieselbe 404-Antwort. */
    @Transactional(readOnly = true)
    public UUID resolveTrip(String token) {
        return links.findActiveTripIdByTokenHash(hash(token))
                .orElseThrow(() -> new NotFoundException("Link nicht gefunden oder widerrufen."));
    }

    @Transactional
    public void deleteByTrip(UUID tripId) {
        links.deleteByTripId(tripId);
    }

    static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 ist in jeder JVM verfügbar", e);
        }
    }

    /** Neuer Link mit Klartext-Token für die einmalige Anzeige. */
    public record CreatedLink(PackingShareLink link, String token) {
    }
}
