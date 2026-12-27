package app.crm.services;

// Partita IVA italiana: undici cifre, l'ultima di controllo. Si controlla solo la forma, senza chiedere a nessuno
public final class ItalianVat {

    private ItalianVat() {
    }

    // "IT" più undici cifre, o null se non è valida
    public static String normalize(String raw) {
        String digits = raw.replaceAll("[\\s.]", "").toUpperCase().replaceFirst("^IT", "");
        if (!digits.matches("[0-9]{11}") || digits.equals("00000000000")) return null;
        int sum = 0;
        for (int i = 0; i < digits.length(); i++) {
            int digit = digits.charAt(i) - '0';
            if (i % 2 == 1) digit = digit * 2 > 9 ? digit * 2 - 9 : digit * 2;
            sum += digit;
        }
        return sum % 10 == 0 ? "IT" + digits : null;
    }
}
