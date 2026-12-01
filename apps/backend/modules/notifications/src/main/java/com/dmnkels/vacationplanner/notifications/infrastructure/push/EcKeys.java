package com.dmnkels.vacationplanner.notifications.infrastructure.push;

import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.security.spec.ECPoint;
import java.util.Base64;

/**
 * Schlüsselformate von Web Push: Kurve P-256 (secp256r1); öffentliche Schlüssel als 65 Byte unkompriert
 * ({@code 04 || x || y}), private als 32 Byte – beides base64url ohne Padding.
 */
final class EcKeys {

    static final String CURVE = "secp256r1";
    static final int COORDINATE_BYTES = 32;
    static final int UNCOMPRESSED_LENGTH = 1 + 2 * COORDINATE_BYTES;
    static final int PRIVATE_LENGTH = COORDINATE_BYTES;

    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64_DECODER = Base64.getUrlDecoder();

    private EcKeys() {
    }

    static ECParameterSpec params() {
        return AlgorithmParametersHolder.PARAMS;
    }

    static KeyPair generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec(CURVE));
            return generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("P-256-Schlüsselerzeugung fehlgeschlagen", e);
        }
    }

    /** 65 Byte unkompriert (beginnt mit {@code 04}). */
    static byte[] toUncompressed(ECPublicKey key) {
        byte[] x = key.getW().getAffineX().toByteArray();
        byte[] y = key.getW().getAffineY().toByteArray();
        byte[] out = new byte[UNCOMPRESSED_LENGTH];
        out[0] = 0x04;
        copyFixed(x, out, 1);
        copyFixed(y, out, 1 + COORDINATE_BYTES);
        return out;
    }

    /** 32 Byte, big-endian, ohne Vorzeichenbyte. */
    static byte[] toRaw(ECPrivateKey key) {
        byte[] out = new byte[PRIVATE_LENGTH];
        copyFixed(key.getS().toByteArray(), out, 0);
        return out;
    }

    static ECPublicKey toPublicKey(byte[] uncompressed) {
        if (uncompressed == null || uncompressed.length != UNCOMPRESSED_LENGTH || uncompressed[0] != 0x04) {
            throw new IllegalArgumentException("Öffentlicher Schlüssel muss 65 Byte unkompriert sein (04 || x || y).");
        }
        BigInteger x = new BigInteger(1, uncompressed, 1, COORDINATE_BYTES);
        BigInteger y = new BigInteger(1, uncompressed, 1 + COORDINATE_BYTES, COORDINATE_BYTES);
        try {
            return (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(new ECPoint(x, y), params()));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Öffentlicher Schlüssel nicht lesbar", e);
        }
    }

    static ECPrivateKey toPrivateKey(byte[] raw) {
        if (raw == null || raw.length != PRIVATE_LENGTH) {
            throw new IllegalArgumentException("Privater Schlüssel muss 32 Byte lang sein.");
        }
        try {
            return (ECPrivateKey) KeyFactory.getInstance("EC").generatePrivate(new ECPrivateKeySpec(new BigInteger(1, raw), params()));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Privater Schlüssel nicht lesbar", e);
        }
    }

    static String base64Url(byte[] bytes) {
        return B64.encodeToString(bytes);
    }

    static byte[] fromBase64Url(String value) {
        try {
            return B64_DECODER.decode(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Wert ist kein base64url.", e);
        }
    }

    /** Kopiert ein BigInteger-Bytearray (mit oder ohne Vorzeichenbyte) rechtsbündig in ein Feld fester Länge. */
    private static void copyFixed(byte[] from, byte[] to, int offset) {
        int start = Math.max(0, from.length - COORDINATE_BYTES);
        System.arraycopy(from, start, to, offset + (COORDINATE_BYTES - (from.length - start)), from.length - start);
    }

    private static final class AlgorithmParametersHolder {
        static final ECParameterSpec PARAMS = init();

        private static ECParameterSpec init() {
            try {
                java.security.AlgorithmParameters parameters = java.security.AlgorithmParameters.getInstance("EC");
                parameters.init(new ECGenParameterSpec(CURVE));
                return parameters.getParameterSpec(ECParameterSpec.class);
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException("P-256 nicht verfügbar", e);
            }
        }
    }
}
