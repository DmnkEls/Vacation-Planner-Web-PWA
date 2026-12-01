package com.dmnkels.vacationplanner.notifications.infrastructure.push;

import com.dmnkels.vacationplanner.notifications.domain.PushKeys;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Herkunftsnachweis des Anwendungsservers nach RFC 8292 (VAPID): ein kurzlebiger JWT (ES256), signiert mit dem
 * Anwendungsschlüssel, im Kopf {@code Authorization: vapid t=<jwt>, k=<öffentlicher Schlüssel>}. Der Push-Dienst
 * prüft die Signatur; Browser und Push-Dienst erkennen daran, für welche Anwendung die Nachricht ist.
 */
final class VapidSigner {

    /** Höchstalter des JWT (RFC 8292 erlaubt bis 24 Stunden); ein Versuch dauert Sekunden. */
    static final int TOKEN_LIFETIME_SECONDS = 12 * 60 * 60;

    private static final JsonMapper JSON = JsonMapper.builder().findAndAddModules().build();

    private VapidSigner() {
    }

    static String authorization(URI endpoint, PushKeys keys, String subject, Instant now) {
        String jwt = jwt(endpoint, keys, subject, now);
        return "vapid t=" + jwt + ", k=" + keys.publicKey();
    }

    /** {@code aud} ist der Ursprung des Push-Dienstes: Schema, Host, Port nur wenn vom Standard abweichend. */
    static String audience(URI endpoint) {
        int port = endpoint.getPort();
        boolean defaultPort = port == -1
                || ("https".equalsIgnoreCase(endpoint.getScheme()) && port == 443)
                || ("http".equalsIgnoreCase(endpoint.getScheme()) && port == 80);
        return endpoint.getScheme().toLowerCase() + "://" + endpoint.getHost().toLowerCase() + (defaultPort ? "" : ":" + port);
    }

    static String jwt(URI endpoint, PushKeys keys, String subject, Instant now) {
        Map<String, Object> header = new LinkedHashMap<>();
        header.put("typ", "JWT");
        header.put("alg", "ES256");
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("aud", audience(endpoint));
        claims.put("exp", now.getEpochSecond() + TOKEN_LIFETIME_SECONDS);
        claims.put("sub", subject);
        String signingInput = EcKeys.base64Url(JSON.writeValueAsBytes(header)) + "." + EcKeys.base64Url(JSON.writeValueAsBytes(claims));
        return signingInput + "." + EcKeys.base64Url(sign(signingInput, keys.privateKey()));
    }

    /** Nur für Tests: Prüfung der Signatur mit dem öffentlichen Schlüssel. */
    static boolean verify(String jwt, String publicKey) {
        String[] parts = jwt.split("\\.");
        if (parts.length != 3) {
            return false;
        }
        try {
            Signature signature = Signature.getInstance("SHA256withECDSAinP1363Format");
            signature.initVerify((ECPublicKey) EcKeys.toPublicKey(EcKeys.fromBase64Url(publicKey)));
            signature.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
            return signature.verify(EcKeys.fromBase64Url(parts[2]));
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    private static byte[] sign(String signingInput, String privateKey) {
        try {
            Signature signature = Signature.getInstance("SHA256withECDSAinP1363Format");
            signature.initSign(EcKeys.toPrivateKey(EcKeys.fromBase64Url(privateKey)));
            signature.update(signingInput.getBytes(StandardCharsets.US_ASCII));
            return signature.sign();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("VAPID-Signatur fehlgeschlagen", e);
        }
    }
}
