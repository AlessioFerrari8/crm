package it.northleap.backend.services;

import it.northleap.backend.entities.MailboxConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchException;

// Un server IMAP finto su loopback, che annota tutto quello che riceve: conta soprattutto quello che NON deve arrivargli
class ImapConnectorTest {

    private static final String PASSWORD = "password-della-casella";

    private final SecretCipher cipher = new SecretCipher("I/9Dwk79ZmEW8GfkJDE0w0EwqKHbH/hgMVpLv+VGEkw=", "");
    private final List<String> received = new CopyOnWriteArrayList<>();
    private ServerSocket server;
    private String greeting = "* OK IMAP4rev1 pronto";

    @BeforeEach
    void start() throws IOException {
        server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
        Thread.ofVirtual().start(() -> {
            while (!server.isClosed()) {
                try (Socket s = server.accept()) {
                    received.add("<connessione>");
                    serve(s);
                } catch (IOException closed) {
                    // il client ha chiuso, o il test è finito
                }
            }
        });
    }

    @AfterEach
    void stop() throws IOException {
        server.close();
    }

    private void serve(Socket s) throws IOException {
        s.getOutputStream().write((greeting + "\r\n").getBytes(StandardCharsets.US_ASCII));
        var in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.US_ASCII));
        for (String line; (line = in.readLine()) != null; ) {
            received.add(line);
            String tag = line.split(" ", 2)[0];
            String reply = line.contains("CAPABILITY") ? "* CAPABILITY IMAP4rev1\r\n" + tag + " OK fatto\r\n"
                    : line.contains("LOGIN") ? tag + " NO [AUTHENTICATIONFAILED] credenziali errate\r\n"
                    : tag + " OK fatto\r\n";
            s.getOutputStream().write(reply.getBytes(StandardCharsets.US_ASCII));
        }
    }

    private MailboxConfig box(int port, boolean ssl) {
        MailboxConfig m = new MailboxConfig();
        m.setHost("127.0.0.1");
        m.setPort(port);
        m.setSsl(ssl);
        m.setUsername("supporto");
        m.setPasswordEnc(cipher.encrypt(PASSWORD));
        return m;
    }

    private String errorOf(ImapConnector connector, MailboxConfig box) {
        Exception e = catchException(() -> connector.open(box, Duration.ofSeconds(2)).close());
        assertThat(e).isNotNull();
        return ImapConnector.describe(e);
    }

    // stessa regola dei webhook: niente connessioni verso la rete interna. Angus, se la nostra socket factory rifiuta, di
    // default riprova con un socket normale: deve restare spento
    @Test
    void un_indirizzo_interno_non_viene_contattato() {
        ImapConnector connector = new ImapConnector(cipher, List.of());

        assertThat(errorOf(connector, box(server.getLocalPort(), false))).contains("MAILBOX_ALLOWED_HOSTS");
        assertThat(errorOf(connector, box(server.getLocalPort(), true))).contains("MAILBOX_ALLOWED_HOSTS");
        assertThat(received).isEmpty();
    }

    @Test
    void un_server_interno_autorizzato_si_usa_anche_senza_tls() {
        ImapConnector connector = new ImapConnector(cipher, List.of("mail.example.test", "127.0.0.1"));

        assertThat(errorOf(connector, box(server.getLocalPort(), false))).isEqualTo("Utente o password non accettati dal server");
        assertThat(String.join("\n", received)).contains("LOGIN supporto " + PASSWORD);
    }

    // SSL spento non vuol dire password in chiaro: senza STARTTLS ci si ferma prima del LOGIN
    @Test
    void senza_starttls_la_password_non_parte() {
        ImapConnector connector = new ImapConnector(cipher, List.of(), address -> true);

        assertThat(errorOf(connector, box(server.getLocalPort(), false))).contains("STARTTLS");
        assertThat(received).isNotEmpty();
        assertThat(String.join("\n", received)).doesNotContain(PASSWORD).doesNotContain("LOGIN");
    }

    // porta chiusa e porta aperta con un altro servizio danno la stessa risposta: il messaggio non serve a scansionare
    @Test
    void il_messaggio_non_distingue_porta_chiusa_e_servizio_diverso() throws IOException {
        greeting = "SSH-2.0-OpenSSH_9.6";
        ImapConnector connector = new ImapConnector(cipher, List.of(), address -> true);
        int closedPort;
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closedPort = s.getLocalPort();
        }

        String otherService = errorOf(connector, box(server.getLocalPort(), false));

        assertThat(otherService).isEqualTo(errorOf(connector, box(closedPort, false)))
                .isEqualTo(errorOf(connector, box(server.getLocalPort(), true)))
                .doesNotContain("127.0.0.1").doesNotContain("SSH");
    }

    @Test
    void una_password_che_non_si_decifra_piu_si_spiega_da_sola() {
        MailboxConfig m = box(server.getLocalPort(), true);
        m.setPasswordEnc("AAAA");

        assertThat(errorOf(new ImapConnector(cipher, List.of()), m)).contains("reinseriscila");
    }
}
