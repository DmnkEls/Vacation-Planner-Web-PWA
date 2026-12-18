package com.dmnkels.vacationplanner.packing.application;

import com.dmnkels.vacationplanner.common.error.NotFoundException;
import com.dmnkels.vacationplanner.packing.domain.PackingShareLink;
import com.dmnkels.vacationplanner.packing.domain.PackingShareLinkRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PackingShareServiceTest {

    /** Speicher im Test: merkt sich nur Hash -> Reise, wie die Datenbank. */
    static class InMemoryLinks implements PackingShareLinkRepository {
        final Map<String, PackingShareLink> byHash = new HashMap<>();
        final Map<UUID, Boolean> revoked = new HashMap<>();
        final List<String> storedHashes = new ArrayList<>();

        @Override
        public void save(PackingShareLink link, String tokenHash) {
            byHash.put(tokenHash, link);
            storedHashes.add(tokenHash);
        }

        @Override
        public Optional<UUID> findActiveTripIdByTokenHash(String tokenHash) {
            PackingShareLink link = byHash.get(tokenHash);
            return link == null || revoked.containsKey(link.id()) ? Optional.empty() : Optional.of(link.tripId());
        }

        @Override
        public List<PackingShareLink> findActiveByTripId(UUID tripId) {
            return byHash.values().stream().filter(l -> l.tripId().equals(tripId) && !revoked.containsKey(l.id())).toList();
        }

        @Override
        public boolean revoke(UUID tripId, UUID linkId, Instant at) {
            PackingShareLink link = byHash.values().stream().filter(l -> l.id().equals(linkId)).findFirst().orElse(null);
            if (link == null || !link.tripId().equals(tripId) || revoked.containsKey(linkId)) {
                return false;
            }
            revoked.put(linkId, true);
            return true;
        }

        @Override
        public void deleteByTripId(UUID tripId) {
            byHash.values().removeIf(l -> l.tripId().equals(tripId));
        }
    }

    @Test
    void tokenResolvesToTripAndIsNotStoredInPlain() {
        InMemoryLinks links = new InMemoryLinks();
        PackingShareService service = new PackingShareService(links);
        UUID trip = UUID.randomUUID();

        PackingShareService.CreatedLink created = service.create(trip, UUID.randomUUID());

        assertThat(service.resolveTrip(created.token())).isEqualTo(trip);
        assertThat(links.storedHashes).doesNotContain(created.token());
        assertThat(links.storedHashes.get(0)).isEqualTo(PackingShareService.hash(created.token()));
        assertThat(links.storedHashes.get(0)).hasSize(64);
    }

    @Test
    void clientTokenIsStoredAsHashAndResolves() {
        InMemoryLinks links = new InMemoryLinks();
        PackingShareService service = new PackingShareService(links);
        UUID trip = UUID.randomUUID();
        String token = "A".repeat(43);

        PackingShareService.CreatedLink created = service.create(trip, UUID.randomUUID(), token);

        assertThat(created.token()).isEqualTo(token);
        assertThat(service.resolveTrip(token)).isEqualTo(trip);
        assertThat(links.storedHashes).doesNotContain(token);
    }

    @Test
    void malformedClientTokenIsRejected() {
        PackingShareService service = new PackingShareService(new InMemoryLinks());

        assertThatThrownBy(() -> service.create(UUID.randomUUID(), UUID.randomUUID(), "zu kurz"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(UUID.randomUUID(), UUID.randomUUID(), "A".repeat(42) + "+"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void unknownTokenIsNotFound() {
        PackingShareService service = new PackingShareService(new InMemoryLinks());

        assertThatThrownBy(() -> service.resolveTrip("gibt-es-nicht"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void revokedLinkNoLongerResolves() {
        PackingShareService service = new PackingShareService(new InMemoryLinks());
        UUID trip = UUID.randomUUID();
        PackingShareService.CreatedLink created = service.create(trip, UUID.randomUUID());

        service.revoke(trip, created.link().id());

        assertThat(service.listActive(trip)).isEmpty();
        assertThatThrownBy(() -> service.resolveTrip(created.token())).isInstanceOf(NotFoundException.class);
    }

    @Test
    void revokingAnotherTripsLinkIsNotFound() {
        InMemoryLinks links = new InMemoryLinks();
        PackingShareService service = new PackingShareService(links);
        PackingShareService.CreatedLink created = service.create(UUID.randomUUID(), UUID.randomUUID());

        assertThatThrownBy(() -> service.revoke(UUID.randomUUID(), created.link().id()))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void tokensAreUnique() {
        PackingShareService service = new PackingShareService(new InMemoryLinks());
        UUID trip = UUID.randomUUID();

        String first = service.create(trip, UUID.randomUUID()).token();
        String second = service.create(trip, UUID.randomUUID()).token();

        assertThat(first).isNotEqualTo(second);
        assertThat(first.length()).isGreaterThanOrEqualTo(40);
    }
}
