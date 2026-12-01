package com.dmnkels.vacationplanner.notifications.infrastructure.push;

import org.junit.jupiter.api.Test;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.interfaces.ECPublicKey;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebPushEncryptorTest {

    /** RFC 5869, Test Case 1 (SHA-256). */
    @Test
    void hkdfEntsprichtDemTestvektorAusRfc5869() {
        byte[] ikm = hex("0b".repeat(22));
        byte[] salt = hex("000102030405060708090a0b0c");
        byte[] info = hex("f0f1f2f3f4f5f6f7f8f9");
        byte[] prk = Hkdf.extract(salt, ikm);
        assertThat(hex(prk)).isEqualTo("077709362c2e32df0ddc3f0dc47bba6390b6c73bb50f9c3122ec844ad7c2b3e5");
        assertThat(hex(Hkdf.expand(prk, info, 42))).isEqualTo(
                "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865");
    }

    @Test
    void derBrowserKannMitSeinemSchluesselUndAuthEntschluesseln() throws Exception {
        KeyPair browser = generate();
        byte[] browserPublic = EcKeys.toUncompressed((ECPublicKey) browser.getPublic());
        byte[] auth = new byte[16];
        Arrays.fill(auth, (byte) 0xA7);
        byte[] plaintext = "{\"title\":\"In 7 Tagen: Hotel\"}".getBytes(StandardCharsets.UTF_8);
        KeyPair sender = generate();

        byte[] message = WebPushEncryptor.encrypt(plaintext, browserPublic, auth, sender);

        // Kopf (86 Byte, wie im Beispiel des RFC): salt (16) ‖ rs (4) ‖ idlen (1) ‖ keyid (65) – der Rest ist
        // Chiffre mit 16 Byte Tag.
        byte[] senderPublic = EcKeys.toUncompressed((ECPublicKey) sender.getPublic());
        assertThat(message.length).isEqualTo(86 + plaintext.length + 1 + 16);
        assertThat(message[16] << 24 | message[17] << 16 | message[18] << 8 | message[19] & 0xFF).isEqualTo(4096);
        assertThat(message[20] & 0xFF).isEqualTo(65);
        assertThat(Arrays.copyOfRange(message, 21, 86)).isEqualTo(senderPublic);

        byte[] decrypted = decrypt(message, browser, auth);
        assertThat(decrypted).isEqualTo(plaintext);
    }

    @Test
    void jedeNachrichtHatEinNeuesSaltUndEinenNeuenSchluessel() {
        KeyPair browser = generate();
        byte[] browserPublic = EcKeys.toUncompressed((ECPublicKey) browser.getPublic());
        byte[] auth = new byte[16];
        byte[] first = WebPushEncryptor.encrypt(new byte[]{1}, browserPublic, auth, generate());
        byte[] second = WebPushEncryptor.encrypt(new byte[]{1}, browserPublic, auth, generate());
        assertThat(Arrays.copyOfRange(first, 0, 16)).isNotEqualTo(Arrays.copyOfRange(second, 0, 16));
    }

    @Test
    void zuLangeNutzlastWirdAbgelehnt() {
        KeyPair browser = generate();
        byte[] browserPublic = EcKeys.toUncompressed((ECPublicKey) browser.getPublic());
        assertThatThrownBy(() -> WebPushEncryptor.encrypt(new byte[4080], browserPublic, new byte[16], generate()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void schluesselFormateUeberlebenDasBase64urlRoundTrip() {
        KeyPair pair = generate();
        byte[] raw = EcKeys.toRaw((java.security.interfaces.ECPrivateKey) pair.getPrivate());
        byte[] uncompressed = EcKeys.toUncompressed((ECPublicKey) pair.getPublic());
        assertThat(raw).hasSize(32);
        assertThat(uncompressed).hasSize(65);
        assertThat(EcKeys.toUncompressed(EcKeys.toPublicKey(EcKeys.fromBase64Url(EcKeys.base64Url(uncompressed)))))
                .isEqualTo(uncompressed);
        assertThat(EcKeys.toRaw(EcKeys.toPrivateKey(EcKeys.fromBase64Url(EcKeys.base64Url(raw))))).isEqualTo(raw);
        assertThatThrownBy(() -> EcKeys.toPublicKey(new byte[64])).isInstanceOf(IllegalArgumentException.class);
    }

    /** Entschlüsselung wie im Browser (RFC 8291, Empfängerseite) – unabhängig vom Produktionscode außer HKDF. */
    private static byte[] decrypt(byte[] message, KeyPair browser, byte[] auth) throws Exception {
        byte[] senderPublic = Arrays.copyOfRange(message, 21, 86); // keyid des Kopfs
        byte[] ciphertext = Arrays.copyOfRange(message, 86, message.length);
        KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(browser.getPrivate());
        agreement.doPhase(EcKeys.toPublicKey(senderPublic), true);
        byte[] shared = agreement.generateSecret();
        byte[] prkKey = Hkdf.derive(auth, shared, concat("WebPush: info".getBytes(StandardCharsets.UTF_8),
                EcKeys.toUncompressed((ECPublicKey) browser.getPublic()), senderPublic), 32);
        byte[] cek = Hkdf.derive(new byte[32], prkKey, concat("Content-Encoding: aes128gcm".getBytes(StandardCharsets.UTF_8), new byte[]{0}), 16);
        byte[] nonce = Hkdf.derive(new byte[32], prkKey, concat("Content-Encoding: nonce".getBytes(StandardCharsets.UTF_8), new byte[]{0}), 12);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(cek, "AES"), new GCMParameterSpec(128, nonce));
        byte[] record = cipher.doFinal(ciphertext);
        assertThat(record[record.length - 1]).isEqualTo((byte) 0x02); // Trenner vor dem (leeren) Padding
        return Arrays.copyOf(record, record.length - 1);
    }

    private static byte[] concat(byte[]... parts) {
        byte[] out = new byte[Arrays.stream(parts).mapToInt(p -> p.length).sum()];
        int offset = 0;
        for (byte[] part : parts) {
            System.arraycopy(part, 0, out, offset, part.length);
            offset += part.length;
        }
        return out;
    }

    private static KeyPair generate() {
        return EcKeys.generate();
    }

    private static byte[] hex(String hex) {
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16);
        }
        return out;
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
