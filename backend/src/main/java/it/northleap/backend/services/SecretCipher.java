package it.northleap.backend.services;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;


// AES-256-GCM. Il nonce è random per ogni cifratura e viaggia in testa al ciphertext: è pubblico
// per definizione, quello che non deve ripetersi con la stessa chiave.
// GCM autentica anche il testo, quindi un valore manomesso nel db non decifra, solleva e non restituisce
// spazzatura :)
//
// Un valore salvato è v1.<id della chiave>.<base64>. L'id dice quale chiave serve: per cambiarla, la vecchia si sposta fra
// le precedenti e quello che ha cifrato resta leggibile. I valori senza prefisso sono quelli scritti prima di questo formato
@Service
public class SecretCipher {

    private static final String VERSION = "v1.";
    private static final int IV_LEN = 12; // 96 bit, il default di gcm
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Map<String, SecretKeySpec> keys = new LinkedHashMap<>();
    // versione e id della chiave in uso
    private final String header;

    // nessun deafult nel codice, come JWT_ACCESS_SECRET: se la chiave manca, l'app non parte. Una chiave di default in un repo è una
    // chiave pubblica. Si genera con: openssl rand -base64 32
    public SecretCipher(@Value("${app.crypto.secret-key}") String base64Key,
                        @Value("${app.crypto.previous-keys:}") String previousKeys) {
        this.header = VERSION + addKey(base64Key);
        for (String previous : previousKeys.split(",")) {
            if (!previous.isBlank()) addKey(previous.strip());
        }
    }

    private String addKey(String base64Key) {
        byte[] raw = Base64.getDecoder().decode(base64Key);
        if (raw.length != 32) {
            throw new IllegalArgumentException("app.crypto.secret-key must be 32 bytes, base64 encoded");
        }
        try {
            String id = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw), 0, 4);
            keys.put(id, new SecretKeySpec(raw, "AES"));
            return id;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    // né il base64 di prima né un segreto in chiaro hanno un punto dopo due caratteri
    public static boolean isEncrypted(String stored) {
        return stored.startsWith(VERSION);
    }

    public String encrypt(String plain) {
        try {
            byte[] iv = new byte[IV_LEN];
            RANDOM.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, keys.get(header.substring(VERSION.length())), new GCMParameterSpec(TAG_BITS, iv));
            c.updateAAD(header.getBytes(StandardCharsets.UTF_8));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));

            byte[] out = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(ct, 0, out, iv.length, ct.length);
            return header + "." + Base64.getEncoder().encodeToString(out);
        } catch (Exception e) {
            // il messaggio non deve contenere il testo i nchiaro
            throw new IllegalStateException("Cannot encrypt secret", e);
        }
    }

    public String decrypt(String stored) {
        if (!isEncrypted(stored)) {
            return decryptUnversioned(stored);
        }
        int end = stored.lastIndexOf('.');
        String usedHeader = stored.substring(0, end);
        SecretKeySpec key = keys.get(usedHeader.substring(VERSION.length()));
        if (key == null) {
            throw new IllegalStateException("Cannot decrypt secret: its key is neither the current nor a previous one");
        }
        try {
            return open(key, usedHeader, stored.substring(end + 1));
        } catch (Exception e) {
            throw new IllegalStateException("Cannot decrypt secret", e);
        }
    }

    // qui non c'è scritto con quale chiave: si provano tutte, e il tag di GCM riconosce quella giusta
    private String decryptUnversioned(String stored) {
        Exception last = null;
        for (SecretKeySpec key : keys.values()) {
            try {
                return open(key, "", stored);
            } catch (Exception e) {
                last = e;
            }
        }
        throw new IllegalStateException("Cannot decrypt secret", last);
    }

    private static String open(SecretKeySpec key, String authenticated, String base64) throws GeneralSecurityException {
        byte[] all = Base64.getDecoder().decode(base64);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, all, 0, IV_LEN));
        c.updateAAD(authenticated.getBytes(StandardCharsets.UTF_8));
        return new String(c.doFinal(all, IV_LEN, all.length - IV_LEN), StandardCharsets.UTF_8);
    }

    // il segreto TOTP è binario, passa da Base64, non da new String(bytes)
    public String encryptBytes(byte[] plain) {
        return encrypt(Base64.getEncoder().encodeToString(plain));
    }

    public byte[] decryptBytes(String stored) {
        return Base64.getDecoder().decode(decrypt(stored));
    }
}
