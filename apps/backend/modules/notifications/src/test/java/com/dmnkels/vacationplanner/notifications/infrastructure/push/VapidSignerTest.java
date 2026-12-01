package com.dmnkels.vacationplanner.notifications.infrastructure.push;

import com.dmnkels.vacationplanner.notifications.domain.PushKeys;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.time.Instant;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class VapidSignerTest {

    private static final JsonMapper JSON = JsonMapper.builder().findAndAddModules().build();
    private static final Instant NOW = Instant.parse("2026-11-29T10:15:30Z");

    @Test
    void authorizationHeaderTraegtJwtUndOeffentlichenSchluessel() {
        PushKeys keys = keys();
        String header = VapidSigner.authorization(URI.create("https://push.example.net/fcm/send/abc"), keys,
                "mailto:admin@example.net", NOW);

        assertThat(header).startsWith("vapid t=").contains(", k=" + keys.publicKey());
        String jwt = header.substring("vapid t=".length(), header.length() - (", k=" + keys.publicKey()).length());
        assertThat(VapidSigner.verify(jwt, keys.publicKey())).isTrue();
        assertThat(VapidSigner.verify(jwt, keys().publicKey())).isFalse();

        JsonNode headerJson = JSON.readTree(decode(jwt.split("\\.")[0]));
        assertThat(headerJson.get("alg").asString()).isEqualTo("ES256");
        assertThat(headerJson.get("typ").asString()).isEqualTo("JWT");
        JsonNode claims = JSON.readTree(decode(jwt.split("\\.")[1]));
        assertThat(claims.get("aud").asString()).isEqualTo("https://push.example.net");
        assertThat(claims.get("exp").asLong()).isEqualTo(NOW.getEpochSecond() + 12 * 60 * 60);
        assertThat(claims.get("sub").asString()).isEqualTo("mailto:admin@example.net");
    }

    @Test
    void audienceLaesstStandardportsWegUndBehaeltAndere() {
        assertThat(VapidSigner.audience(URI.create("https://fcm.googleapis.com/fcm/send/x"))).isEqualTo("https://fcm.googleapis.com");
        assertThat(VapidSigner.audience(URI.create("https://push.example.net:443/x"))).isEqualTo("https://push.example.net");
        assertThat(VapidSigner.audience(URI.create("http://localhost:80/push/x"))).isEqualTo("http://localhost");
        assertThat(VapidSigner.audience(URI.create("http://localhost:8080/push/x"))).isEqualTo("http://localhost:8080");
        assertThat(VapidSigner.audience(URI.create("https://localhost:8443/push/x"))).isEqualTo("https://localhost:8443");
    }

    private static String decode(String base64url) {
        return new String(Base64.getUrlDecoder().decode(base64url), StandardCharsets.UTF_8);
    }

    private static PushKeys keys() {
        KeyPair pair = EcKeys.generate();
        return new PushKeys(EcKeys.base64Url(EcKeys.toUncompressed((ECPublicKey) pair.getPublic())),
                EcKeys.base64Url(EcKeys.toRaw((ECPrivateKey) pair.getPrivate())));
    }
}
