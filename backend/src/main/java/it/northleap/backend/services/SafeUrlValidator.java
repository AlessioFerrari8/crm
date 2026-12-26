package it.northleap.backend.services;

import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.function.Predicate;

// Guardia anti-SSRF per gli URL scritti nella configurazione di un workflow. Due controlli separati: la forma dell'URL prima
// di partire, gli indirizzi nel momento in cui ci si connette. Un "è sicuro?" chiesto in anticipo non basta: fra la
// domanda e la connessione il DNS può rispondere altro (rebinding). Li usa SafeHttpClient
final class SafeUrlValidator {

    private SafeUrlValidator() { }

    static class BlockedUrlException extends UnknownHostException {
        BlockedUrlException(String message) {
            super(message);
        }
    }

    @FunctionalInterface
    interface DnsResolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    static URI parse(String rawUrl) throws BlockedUrlException {
        URI u;
        try {
            u = new URI(rawUrl);
        } catch (URISyntaxException | NullPointerException e) {
            throw new BlockedUrlException("URL non valido");
        }
        if (!"http".equalsIgnoreCase(u.getScheme()) && !"https".equalsIgnoreCase(u.getScheme())) {
            throw new BlockedUrlException("Schema non consentito");
        }
        // http://sito-fidato@169.254.169.254/ : quello prima della chiocciola non è l'host
        if (u.getHost() == null || u.getHost().isEmpty() || u.getUserInfo() != null) {
            throw new BlockedUrlException("Host non consentito");
        }
        String host = u.getHost().toLowerCase(Locale.ROOT);
        if (host.equals("localhost") || host.endsWith(".localhost") || host.endsWith(".local") || host.endsWith(".internal")) {
            throw new BlockedUrlException("Host non consentito");
        }
        return URI.create(u.toASCIIString());
    }

    // basta un indirizzo non ammesso per rifiutarli tutti: un nome che ne mescola di pubblici e interni non è un errore onesto
    static InetAddress[] resolve(String host, DnsResolver dns, Predicate<InetAddress> allowed) throws UnknownHostException {
        InetAddress[] all = dns.resolve(host);
        for (InetAddress a : all) {
            if (!allowed.test(a)) throw new BlockedUrlException("Indirizzo non consentito");
        }
        return all;
    }
}
