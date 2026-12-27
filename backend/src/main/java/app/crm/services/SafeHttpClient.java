package app.crm.services;

import jakarta.annotation.PreDestroy;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.config.TlsConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.SocketConfig;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

// Richieste verso URL scelti da un utente (azioni send_webhook e call_api). L'host si risolve una volta sola, dentro il client:
// gli indirizzi controllati sono gli stessi a cui ci si connette, mentre Host, SNI e certificato restano sul nome. È il motivo
// per cui qui c'è HttpClient 5 e non RestClient: quello del JDK non permette di sostituire il DNS
@Component
public class SafeHttpClient {

    private static final Set<String> METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE");

    private final CloseableHttpClient http;

    @Autowired
    public SafeHttpClient(@Value("${app.name}") String appName) {
        this(appName, InetAddress::getAllByName, PublicAddresses::isPublic, Duration.ofSeconds(5), Duration.ofSeconds(10));
    }

    // seam di testabilità: DNS finto e server su loopback
    SafeHttpClient(String appName, SafeUrlValidator.DnsResolver dns, Predicate<InetAddress> allowed, Duration connect, Duration response) {
        Timeout connectTimeout = Timeout.of(connect);
        Timeout responseTimeout = Timeout.of(response);
        var connections = PoolingHttpClientConnectionManagerBuilder.create()
                .setDnsResolver(new GuardedDns(dns, allowed))
                .setDefaultConnectionConfig(ConnectionConfig.custom().setConnectTimeout(connectTimeout).setSocketTimeout(responseTimeout).build())
                // senza questi due un server che accetta e poi tace durante l'handshake TLS terrebbe il thread per minuti
                .setDefaultSocketConfig(SocketConfig.custom().setSoTimeout(responseTimeout).build())
                .setDefaultTlsConfig(TlsConfig.custom().setHandshakeTimeout(responseTimeout).build())
                .setMaxConnPerRoute(20)
                .setMaxConnTotal(50)
                .build();
        // nessun redirect: la destinazione successiva la sceglierebbe il server chiamato. E nessun proxy di sistema: il nome lo
        // risolverebbe lui, fuori da questo controllo
        this.http = HttpClients.custom()
                .setConnectionManager(connections)
                .setDefaultRequestConfig(RequestConfig.custom().setConnectionRequestTimeout(connectTimeout).setResponseTimeout(responseTimeout).build())
                .disableRedirectHandling()
                .disableAutomaticRetries()
                .disableCookieManagement()
                .disableAuthCaching()
                // in un'intestazione stanno solo caratteri semplici
                .setUserAgent(appName.replaceAll("[^A-Za-z0-9._-]+", "-"))
                .build();
    }

    /** Lo status della risposta. BlockedUrlException se l'URL o l'indirizzo non sono ammessi, IOException se non risponde. */
    public int send(String method, String url, String json, Map<String, String> headers) throws IOException {
        URI uri = SafeUrlValidator.parse(url);
        if (!METHODS.contains(method)) {
            throw new SafeUrlValidator.BlockedUrlException("Metodo non consentito");
        }
        HttpUriRequestBase request = new HttpUriRequestBase(method, uri);
        request.setEntity(new StringEntity(json, ContentType.APPLICATION_JSON));
        headers.forEach(request::addHeader);
        try {
            return http.executeOpen(null, request, null).getCode();
        } finally {
            // si taglia la connessione invece di chiudere la risposta: close() leggerebbe prima tutto il corpo, e chi risponde
            // all'infinito terrebbe occupato il thread
            request.abort();
        }
    }

    @PreDestroy
    void close() throws IOException {
        http.close();
    }

    private record GuardedDns(SafeUrlValidator.DnsResolver dns, Predicate<InetAddress> allowed)
            implements org.apache.hc.client5.http.DnsResolver {

        @Override
        public InetAddress[] resolve(String host) throws UnknownHostException {
            return SafeUrlValidator.resolve(host, dns, allowed);
        }

        @Override
        public String resolveCanonicalHostname(String host) {
            return host;
        }
    }
}
