package com.dmnkels.vacationplanner.notifications.infrastructure.push;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;

/** HKDF mit HMAC-SHA256 (RFC 5869) – Grundlage der Schlüsselableitung in RFC 8291. */
final class Hkdf {

    private static final String HMAC = "HmacSHA256";

    private Hkdf() {
    }

    static byte[] extract(byte[] salt, byte[] ikm) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(salt.length == 0 ? new byte[32] : salt, HMAC));
            return mac.doFinal(ikm);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HKDF extract fehlgeschlagen", e);
        }
    }

    static byte[] expand(byte[] prk, byte[] info, int length) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(prk, HMAC));
            byte[] out = new byte[length];
            byte[] t = new byte[0];
            int offset = 0;
            for (int i = 1; offset < length; i++) {
                mac.update(t);
                mac.update(info);
                mac.update((byte) i);
                t = mac.doFinal();
                int n = Math.min(t.length, length - offset);
                System.arraycopy(t, 0, out, offset, n);
                offset += n;
            }
            return out;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HKDF expand fehlgeschlagen", e);
        }
    }

    /** extract mit {@code salt}, dann expand mit {@code info} auf {@code length} Byte. */
    static byte[] derive(byte[] salt, byte[] ikm, byte[] info, int length) {
        return expand(extract(salt, ikm), info, length);
    }
}
