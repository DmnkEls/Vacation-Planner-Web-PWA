package com.dmnkels.vacationplanner.notifications.infrastructure.push;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.util.Arrays;

/**
 * Nachrichtenverschlüsselung für Web Push nach RFC 8291, Kodierung {@code aes128gcm}
 * (eine Aufzeichnung, kein Padding, {@code rs} = 4096). Der Push-Dienst sieht nur Chiffre; entschlüsseln kann
 * nur der Browser mit seinem privaten Schlüssel und dem Geheimnis {@code auth}.
 *
 * <pre>
 * PRK_key   = HKDF(salt = auth,            ikm = ECDH(ephemeral, ua_public), info = "WebPush: info" ‖ ua_public ‖ as_public, 32)
 * CEK       = HKDF(salt = 0³²,             ikm = PRK_key, info = "Content-Encoding: aes128gcm" ‖ 0x00, 16)
 * NONCE     = HKDF(salt = 0³²,             ikm = PRK_key, info = "Content-Encoding: nonce" ‖ 0x00, 12)
 * Nachricht = salt(16) ‖ rs(4, big-endian) ‖ idlen(1) ‖ keyid(65, öffentlicher Schlüssel des Senders)
 *            ‖ AES-128-GCM(CEK, NONCE, Klartext ‖ 0x02)
 * </pre>
 */
final class WebPushEncryptor {

    static final int RECORD_SIZE = 4096;
    /** salt(16) ‖ rs(4) ‖ idlen(1) ‖ keyid(65) */
    static final int HEADER_LENGTH = 86;
    private static final byte[] ZERO_SALT = new byte[32];
    private static final byte PADDING_DELIMITER = 0x02;
    private static final byte[] INFO_PREFIX = "WebPush: info".getBytes(StandardCharsets.UTF_8);
    private static final byte[] INFO_CEK = "Content-Encoding: aes128gcm".getBytes(StandardCharsets.UTF_8);
    private static final byte[] INFO_NONCE = "Content-Encoding: nonce".getBytes(StandardCharsets.UTF_8);
    private static final SecureRandom RANDOM = new SecureRandom();

    private WebPushEncryptor() {
    }

    /**
     * @param plaintext      Nutzlast (JSON), höchstens {@link #RECORD_SIZE} − 17 Byte
     * @param uaPublic       öffentlicher Schlüssel des Geräts, 65 Byte unkompriert
     * @param uaAuth         Geheimnis des Geräts, 16 Byte
     * @param senderKeys     neu erzeugtes, für diese Nachricht einmaliges P-256-Paar des Anwendungsservers
     * @return Körper der HTTP-Anfrage ({@code Content-Encoding: aes128gcm})
     */
    static byte[] encrypt(byte[] plaintext, byte[] uaPublic, byte[] uaAuth, KeyPair senderKeys) {
        if (plaintext.length + 1 > RECORD_SIZE - 16) {
            throw new IllegalArgumentException("Nutzlast zu lang für Web Push (maximal 4079 Byte).");
        }
        byte[] senderPublic = EcKeys.toUncompressed((ECPublicKey) senderKeys.getPublic());
        byte[] shared = ecdh(senderKeys, EcKeys.toPublicKey(uaPublic));
        byte[] prkKey = Hkdf.derive(uaAuth, shared, concat(INFO_PREFIX, uaPublic, senderPublic), 32);
        byte[] cek = Hkdf.derive(ZERO_SALT, prkKey, concat(INFO_CEK, new byte[]{0}), 16);
        byte[] nonce = Hkdf.derive(ZERO_SALT, prkKey, concat(INFO_NONCE, new byte[]{0}), 12);

        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        byte[] record = Arrays.copyOf(plaintext, plaintext.length + 1);
        record[plaintext.length] = PADDING_DELIMITER;
        byte[] ciphertext = gcmEncrypt(cek, nonce, record);

        byte[] out = new byte[HEADER_LENGTH + ciphertext.length];
        System.arraycopy(salt, 0, out, 0, 16);
        out[16] = (byte) (RECORD_SIZE >>> 24);
        out[17] = (byte) (RECORD_SIZE >>> 16);
        out[18] = (byte) (RECORD_SIZE >>> 8);
        out[19] = (byte) RECORD_SIZE;
        // keyid: der öffentliche Schlüssel des Senders gehört hier hinein (RFC 8291, Abschnitte 2 und 3.1; das
        // Beispiel in Anhang A zeigt den 86-Oktett-Kopf) – der Browser kennt ihn sonst nicht und kann nicht
        // entschlüsseln.
        out[20] = (byte) senderPublic.length;
        System.arraycopy(senderPublic, 0, out, 21, senderPublic.length);
        System.arraycopy(ciphertext, 0, out, HEADER_LENGTH, ciphertext.length);
        return out;
    }

    private static byte[] ecdh(KeyPair senderKeys, ECPublicKey receiver) {
        try {
            KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
            agreement.init(senderKeys.getPrivate());
            agreement.doPhase(receiver, true);
            byte[] secret = agreement.generateSecret();
            // SunEC liefert die x-Koordinate (32 Byte); andere Provider stellen eine 0 voran oder liefern den Punkt.
            if (secret.length == 33 && secret[0] == 0) {
                return Arrays.copyOfRange(secret, 1, 33);
            }
            if (secret.length == 65 && secret[0] == 4) {
                return Arrays.copyOfRange(secret, 1, 33);
            }
            if (secret.length != 32) {
                throw new IllegalStateException("Unerwartete Länge des ECDH-Geheimnisses: " + secret.length);
            }
            return secret;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("ECDH fehlgeschlagen", e);
        }
    }

    private static byte[] gcmEncrypt(byte[] key, byte[] nonce, byte[] record) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
            return cipher.doFinal(record);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM fehlgeschlagen", e);
        }
    }

    private static byte[] concat(byte[]... parts) {
        int length = 0;
        for (byte[] part : parts) {
            length += part.length;
        }
        byte[] out = new byte[length];
        int offset = 0;
        for (byte[] part : parts) {
            System.arraycopy(part, 0, out, offset, part.length);
            offset += part.length;
        }
        return out;
    }
}
