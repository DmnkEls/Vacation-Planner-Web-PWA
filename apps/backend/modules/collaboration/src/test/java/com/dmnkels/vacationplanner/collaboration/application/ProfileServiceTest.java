package com.dmnkels.vacationplanner.collaboration.application;

import com.dmnkels.vacationplanner.collaboration.domain.UserProfile;
import com.dmnkels.vacationplanner.collaboration.domain.UserProfileRepository;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ProfileServiceTest {

    /** Speichert wie die Datenbank: je Nutzer ein Eintrag, der letzte gewinnt. */
    static final class InMemoryProfiles implements UserProfileRepository {
        final Map<UUID, UserProfile> rows = new LinkedHashMap<>();

        @Override
        public void upsert(UserProfile profile) {
            rows.put(profile.userId(), profile);
        }

        @Override
        public List<UserProfile> findAllByIds(Collection<UUID> userIds) {
            List<UserProfile> result = new ArrayList<>();
            userIds.forEach(id -> {
                if (rows.containsKey(id)) {
                    result.add(rows.get(id));
                }
            });
            return result;
        }
    }

    private final InMemoryProfiles repo = new InMemoryProfiles();
    private final ProfileService service = new ProfileService(repo);

    @Test
    void displayNamePrefersNameThenUsernameThenEmail() {
        assertThat(ProfileService.displayName("  Anna Muster ", "anna", "anna@example.org")).isEqualTo("Anna Muster");
        assertThat(ProfileService.displayName(" ", " anna ", "anna@example.org")).isEqualTo("anna");
        assertThat(ProfileService.displayName(null, null, "anna.m@example.org")).isEqualTo("anna.m");
        assertThat(ProfileService.displayName(null, null, null)).isEqualTo("Unbekannt");
    }

    @Test
    void emailWithoutLocalPartGivesUnknownInsteadOfEmptyName() {
        assertThat(ProfileService.displayName(null, null, "@example.org")).isEqualTo("Unbekannt");
        assertThat(ProfileService.displayName(null, "", "  @example.org")).isEqualTo("Unbekannt");
        assertThat(ProfileService.displayName(null, null, "keine-mail")).isEqualTo("Unbekannt");
    }

    @Test
    void longNameIsCutToTheColumnWidthSoTheAppStillStarts() {
        String name = "A".repeat(500);
        String shown = ProfileService.displayName(name, null, null);
        assertThat(shown).hasSize(ProfileService.MAX_NAME);
    }

    @Test
    void cuttingNeverSplitsAnEmoji() {
        // 199 Zeichen, danach ein Emoji aus zwei UTF-16-Teilen: Schnitt bei 200 läge mitten im Emoji
        String name = "A".repeat(ProfileService.MAX_NAME - 1) + "😀" + "B";
        String shown = ProfileService.displayName(name, null, null);
        assertThat(shown).hasSize(ProfileService.MAX_NAME - 1);
        assertThat(Character.isHighSurrogate(shown.charAt(shown.length() - 1))).isFalse();
    }

    @Test
    void touchStoresAndUpdatesTheProfile() {
        UUID id = UUID.randomUUID();
        service.touch(id, "Anna", null, "anna@example.org");
        service.touch(id, "Anna M.", null, "anna@example.org");

        assertThat(repo.rows).hasSize(1);
        assertThat(repo.rows.get(id).displayName()).isEqualTo("Anna M.");
        assertThat(repo.rows.get(id).email()).isEqualTo("anna@example.org");
    }

    @Test
    void blankOrOverlongEmailIsNotStored() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        service.touch(a, "A", null, "  ");
        service.touch(b, "B", null, "x".repeat(ProfileService.MAX_EMAIL) + "@example.org");

        assertThat(repo.rows.get(a).email()).isNull();
        assertThat(repo.rows.get(b).email()).isNull();
    }

    @Test
    void byIdsReturnsOnlyKnownProfiles() {
        UUID known = UUID.randomUUID();
        service.touch(known, "Anna", null, null);

        Map<UUID, UserProfile> found = service.byIds(List.of(known, UUID.randomUUID()));

        assertThat(found).containsOnlyKeys(known);
    }
}
