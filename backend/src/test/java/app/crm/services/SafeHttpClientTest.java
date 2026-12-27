package app.crm.services;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

// Il server vero sta su loopback, che il guard blocca: dove serve arrivarci il test passa un predicato che lo ammette
class SafeHttpClientTest {

    private static final Duration SHORT = Duration.ofMillis(400);

    private HttpServer server;
    private int port;
    private final List<String> hits = new CopyOnWriteArrayList<>();
    private final List<String> lookups = new CopyOnWriteArrayList<>();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/", ex -> {
            hits.add(ex.getRequestMethod() + " " + ex.getRequestURI() + " host=" + ex.getRequestHeaders().getFirst("Host")
                    + " sig=" + ex.getRequestHeaders().getFirst("X-Signature")
                    + " body=" + new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            switch (ex.getRequestURI().getPath()) {
                case "/redirect" -> {
                    ex.getResponseHeaders().add("Location", "http://hooks.example.test:" + port + "/interno");
                    ex.sendResponseHeaders(302, -1);
                }
                case "/infinito" -> {
                    ex.sendResponseHeaders(200, 0);
                    try (OutputStream out = ex.getResponseBody()) {
                        while (true) out.write(new byte[8192]);
                    } catch (IOException clientGone) {
                        // il client ha chiuso senza leggere: è quello che si vuole
                    }
                }
                default -> ex.sendResponseHeaders(204, -1);
            }
            ex.close();
        });
        server.start();
        port = server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private SafeHttpClient lenient() {
        return new SafeHttpClient("Test CRM", host -> {
            lookups.add(host);
            return new InetAddress[]{InetAddress.getLoopbackAddress()};
        }, address -> true, SHORT, SHORT);
    }

    @Test
    void risolve_una_volta_sola_e_mantiene_l_host_originale() throws Exception {
        int status = lenient().send("POST", "http://hooks.example.test:" + port + "/in?a=1", "{\"x\":1}", Map.of("X-Signature", "abc"));

        assertThat(status).isEqualTo(204);
        assertThat(lookups).containsExactly("hooks.example.test");
        assertThat(hits).containsExactly("POST /in?a=1 host=hooks.example.test:" + port + " sig=abc body={\"x\":1}");
    }

    // la connessione si taglia a ogni risposta: se non tornasse libera, oltre il limite per host il pool si fermerebbe
    @Test
    void le_connessioni_si_liberano() throws Exception {
        SafeHttpClient client = lenient();
        for (int i = 0; i < 30; i++) client.send("POST", "http://hooks.example.test:" + port + "/in", "{}", Map.of());

        assertThat(hits).hasSize(30);
    }

    // il cuore dell'SSRF: il nome è pubblico, l'indirizzo a cui ci si connette no
    @Test
    void un_nome_che_porta_a_un_indirizzo_interno_non_viene_contattato() {
        SafeHttpClient client = new SafeHttpClient("Test CRM", h -> new InetAddress[]{InetAddress.getLoopbackAddress()},
                PublicAddresses::isPublic, SHORT, SHORT);

        assertThatThrownBy(() -> client.send("POST", "http://rebind.example.test:" + port + "/", "{}", Map.of()))
                .isInstanceOf(SafeUrlValidator.BlockedUrlException.class);
        assertThat(hits).isEmpty();
    }

    @Test
    void basta_un_indirizzo_interno_fra_quelli_risolti() {
        SafeHttpClient client = new SafeHttpClient("Test CRM", h -> new InetAddress[]{InetAddress.getByName("93.184.216.34"), InetAddress.getLoopbackAddress()},
                PublicAddresses::isPublic, SHORT, SHORT);

        assertThatThrownBy(() -> client.send("POST", "http://multi.example.test:" + port + "/", "{}", Map.of()))
                .isInstanceOf(SafeUrlValidator.BlockedUrlException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://127.0.0.1:%d/", "http://[::1]:%d/", "http://2130706433:%d/", "http://localhost:%d/",
            "http://service.local:%d/", "http://service.internal:%d/", "http://utente@127.0.0.1:%d/", "ftp://127.0.0.1:%d/",
            "file:///etc/passwd", "non un url", ""})
    void il_client_di_produzione_rifiuta_gli_url_interni(String template) {
        String url = template.contains("%d") ? template.formatted(port) : template;

        assertThatThrownBy(() -> new SafeHttpClient("Test CRM").send("POST", url, "{}", Map.of()))
                .isInstanceOf(SafeUrlValidator.BlockedUrlException.class);
        assertThat(hits).isEmpty();
    }

    @Test
    void i_redirect_non_si_seguono() throws Exception {
        assertThat(lenient().send("POST", "http://hooks.example.test:" + port + "/redirect", "{}", Map.of())).isEqualTo(302);
        assertThat(hits).hasSize(1);
    }

    @Test
    void solo_i_metodi_previsti() {
        assertThatThrownBy(() -> lenient().send("TRACE", "http://hooks.example.test:" + port + "/", "{}", Map.of()))
                .isInstanceOf(SafeUrlValidator.BlockedUrlException.class);
        assertThat(hits).isEmpty();
    }

    @Test
    void una_risposta_infinita_non_tiene_occupato_il_thread() {
        int status = assertTimeoutPreemptively(Duration.ofSeconds(5), () ->
                lenient().send("GET", "http://hooks.example.test:" + port + "/infinito", "{}", Map.of()));

        assertThat(status).isEqualTo(200);
    }

    // accetta la connessione e poi tace: senza timeout il thread del workflow resterebbe lì. In https tace già nell'handshake
    @ParameterizedTest
    @ValueSource(strings = {"http", "https"})
    void un_server_muto_va_in_timeout(String scheme) throws IOException {
        try (ServerSocket mute = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            assertTimeoutPreemptively(Duration.ofSeconds(5), () ->
                    assertThatThrownBy(() -> lenient().send("POST", scheme + "://muto.example.test:" + mute.getLocalPort() + "/", "{}", Map.of()))
                            .isInstanceOf(IOException.class));
        }
    }
}
