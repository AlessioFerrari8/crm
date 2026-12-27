package it.northleap.backend.services;

import it.northleap.backend.entities.MailboxConfig;
import it.northleap.backend.exceptions.BadRequestException;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.FolderNotFoundException;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Store;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.net.SocketFactory;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.function.Predicate;

// Apre le caselle IMAP. Host e porta li scrive un utente, quindi valgono le regole dei webhook: solo indirizzi pubblici,
// controllati nel momento della connessione. Chi ha davvero il server di posta nella propria rete lo autorizza per nome
// con MAILBOX_ALLOWED_HOSTS, che sta nell'ambiente e non nell'interfaccia
@Component
public class ImapConnector {

    private final SecretCipher secretCipher;
    private final List<String> allowedHosts;
    private final Predicate<InetAddress> allowedAddress;

    @Autowired
    public ImapConnector(SecretCipher secretCipher, @Value("${app.mailbox.allowed-hosts:}") List<String> allowedHosts) {
        this(secretCipher, allowedHosts, PublicAddresses::isPublic);
    }

    // seam di testabilità: il server finto dei test sta su loopback
    ImapConnector(SecretCipher secretCipher, List<String> allowedHosts, Predicate<InetAddress> allowedAddress) {
        this.secretCipher = secretCipher;
        this.allowedHosts = allowedHosts.stream().map(h -> h.trim().toLowerCase(Locale.ROOT)).toList();
        this.allowedAddress = allowedAddress;
    }

    /** Lo Store già connesso: lo chiude chi chiama. */
    public Store open(MailboxConfig box, Duration readTimeout) throws MessagingException {
        String password;
        try {
            password = secretCipher.decrypt(box.getPasswordEnc());
        } catch (IllegalStateException e) {
            throw new BadRequestException("La password salvata non si decifra più (MFA_SECRET_KEY è cambiata?): reinseriscila");
        }
        boolean trustedHost = allowedHosts.contains(box.getHost().trim().toLowerCase(Locale.ROOT));
        String protocol = box.isSsl() ? "imaps" : "imap";
        // il prefisso deve essere quello del protocollo scelto: con ssl=false le proprietà "imaps" sarebbero ignorate
        String prefix = "mail." + protocol + ".";
        Properties props = new Properties();
        props.put("mail.store.protocol", protocol);
        // senza questi due un server che accetta la connessione e poi tace tiene il thread per sempre, senza nessun errore
        props.put(prefix + "connectiontimeout", "10000");
        props.put(prefix + "timeout", String.valueOf(readTimeout.toMillis()));
        props.put(prefix + "ssl.checkserveridentity", "true");
        // SSL spento = STARTTLS obbligatorio, o la password viaggia in chiaro. Solo nella propria rete si può farne a meno
        props.put("mail.imap.starttls.enable", "true");
        props.put("mail.imap.starttls.required", String.valueOf(!trustedHost));
        props.put(prefix + "socketFactory", new GuardedSocketFactory(trustedHost ? address -> true : allowedAddress));
        // di default, se la factory rifiuta, Angus riprova con un socket normale: il controllo non servirebbe a niente
        props.put(prefix + "socketFactory.fallback", "false");

        Store store = Session.getInstance(props).getStore();
        try {
            store.connect(box.getHost().trim(), box.getPort(), box.getUsername(), password);
            return store;
        } catch (MessagingException | RuntimeException e) {
            store.close();
            throw e;
        }
    }

    // Cosa mostrare a chi configura la casella. L'eccezione vera va nel log: distingue porta chiusa, filtrata e aperta con un
    // altro servizio, e riportarla farebbe del CRM uno scanner di porte
    static String describe(Exception e) {
        if (e instanceof BadRequestException) return e.getMessage();
        if (e instanceof AuthenticationFailedException) return "Utente o password non accettati dal server";
        if (e instanceof FolderNotFoundException) return "La cartella non esiste sul server";
        if (String.valueOf(e.getMessage()).contains("STARTTLS")) {
            return "Il server non offre STARTTLS: attiva SSL (di solito porta 993)";
        }
        return "Connessione non riuscita: controlla host, porta e SSL. Un server nella rete interna va autorizzato con MAILBOX_ALLOWED_HOSTS";
    }

    // Angus prende da qui un socket non connesso, risolve il nome e chiama connect: controllare lì è controllare proprio
    // l'indirizzo a cui ci si collega. TLS e verifica del certificato li aggiunge Angus sopra questo socket
    private static final class GuardedSocketFactory extends SocketFactory {

        private final Predicate<InetAddress> allowed;

        GuardedSocketFactory(Predicate<InetAddress> allowed) {
            this.allowed = allowed;
        }

        @Override
        public Socket createSocket() {
            return new Socket() {
                @Override
                public void connect(SocketAddress endpoint, int timeout) throws IOException {
                    if (!(endpoint instanceof InetSocketAddress target) || target.isUnresolved()) {
                        throw new java.net.UnknownHostException("Host non risolto");
                    }
                    if (!allowed.test(target.getAddress())) {
                        throw new SafeUrlValidator.BlockedUrlException("Indirizzo non consentito");
                    }
                    super.connect(endpoint, timeout);
                }
            };
        }

        @Override
        public Socket createSocket(String host, int port) throws IOException {
            return connected(new InetSocketAddress(host, port), null);
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
            return connected(new InetSocketAddress(host, port), new InetSocketAddress(localHost, localPort));
        }

        @Override
        public Socket createSocket(InetAddress host, int port) throws IOException {
            return connected(new InetSocketAddress(host, port), null);
        }

        @Override
        public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort) throws IOException {
            return connected(new InetSocketAddress(address, port), new InetSocketAddress(localAddress, localPort));
        }

        private Socket connected(InetSocketAddress target, InetSocketAddress local) throws IOException {
            Socket s = createSocket();
            if (local != null) s.bind(local);
            s.connect(target);
            return s;
        }
    }
}
