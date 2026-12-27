package it.northleap.backend.services;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecretCipherTest {

    private static final String KEY = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=";
    private static final String NEW_KEY = "HxwdHh8AAQIDBAUGBwgJCgsMDQ4PEBESExQVFhcYGRo=";
    // scritto da SecretCipher com'era prima della versione: iv + testo cifrato, in base64
    private static final String LEGACY = "iX2ecoOpyYSIINpcmscHPg6Q60PXp8nTiZgXRZnYccStD6CjY/VF0MbOuhkk6Gl1cg4=";
    private static final String PLAIN = "password della casella";

    private final SecretCipher cipher = new SecretCipher(KEY, "");

    @Test
    void i_valori_gia_salvati_si_leggono_ancora() {
        assertThat(cipher.decrypt(LEGACY)).isEqualTo(PLAIN);
    }

    @Test
    void un_valore_nuovo_dice_con_che_versione_e_con_che_chiave_e_stato_cifrato() {
        String stored = cipher.encrypt(PLAIN);

        assertThat(stored).matches("v1\\.[0-9a-f]{8}\\.[A-Za-z0-9+/=]+").doesNotContain(PLAIN);
        assertThat(cipher.decrypt(stored)).isEqualTo(PLAIN);
        assertThat(cipher.decryptBytes(cipher.encryptBytes(new byte[]{0, -1, 7}))).containsExactly(0, -1, 7);
        assertThat(SecretCipher.isEncrypted(stored)).isTrue();
        assertThat(SecretCipher.isEncrypted("0f8a1b".repeat(8))).isFalse();
    }

    // senza, cambiare chiave voleva dire perdere MFA, caselle e calendari di tutti
    @Test
    void dopo_un_cambio_di_chiave_si_legge_quello_scritto_con_la_vecchia() {
        String stored = cipher.encrypt(PLAIN);
        SecretCipher rotated = new SecretCipher(NEW_KEY, KEY);

        assertThat(rotated.decrypt(stored)).isEqualTo(PLAIN);
        assertThat(rotated.decrypt(LEGACY)).isEqualTo(PLAIN);
        assertThat(rotated.encrypt(PLAIN)).isNotEqualTo(stored);
        assertThatThrownBy(() -> cipher.decrypt(rotated.encrypt(PLAIN))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new SecretCipher(NEW_KEY, "").decrypt(LEGACY)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void un_valore_manomesso_non_si_decifra() {
        String stored = cipher.encrypt(PLAIN);
        String last = stored.substring(0, stored.length() - 6) + (stored.charAt(stored.length() - 6) == 'A' ? 'B' : 'A') + stored.substring(stored.length() - 5);

        assertThatThrownBy(() -> cipher.decrypt(last)).isInstanceOf(IllegalStateException.class);
        // l'intestazione è autenticata: toglierla non riporta al formato vecchio
        assertThatThrownBy(() -> cipher.decrypt(stored.substring(stored.lastIndexOf('.') + 1))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void una_chiave_corta_ferma_l_avvio() {
        assertThatThrownBy(() -> new SecretCipher("AAEC", "")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SecretCipher(KEY, "AAEC")).isInstanceOf(IllegalArgumentException.class);
    }
}
