package app.crm.services;

import app.crm.config.StartupGate;
import app.crm.entities.MailboxConfig;
import app.crm.modules.ModuleService;
import app.crm.repositories.MailboxConfigRepository;
import jakarta.mail.Folder;
import jakarta.mail.FolderClosedException;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Store;
import jakarta.mail.UIDFolder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

@ExtendWith(MockitoExtension.class)
class MailScannerServiceTest {

    @Mock private MailboxConfigRepository repository;
    @Mock private MailMessageImporter importer;
    @Mock private ImapConnector connector;

    // la cartella sul server: UID -> messaggio, più la "versione" degli UID
    private final TreeMap<Long, Message> onServer = new TreeMap<>();
    private long uidValidity = 7;

    private final List<Long> imported = new ArrayList<>();
    @Mock private StartupGate startupGate;
    @Mock private ModuleService modules;
    private MailScannerService service;
    private boolean gateOpen = true;
    // il thread della posta: i lavori partono quando lo dice il test
    private final List<Runnable> waiting = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        service = new MailScannerService(repository, importer, connector, startupGate, () -> gateOpen, waiting::add, modules);
        lenient().when(startupGate.isReady()).thenReturn(true);
        lenient().when(modules.isEnabled("channel_email")).thenReturn(true);
        Folder folder = mock(Folder.class, withSettings().extraInterfaces(UIDFolder.class).strictness(org.mockito.quality.Strictness.LENIENT));
        UIDFolder uids = (UIDFolder) folder;
        Store store = mock(Store.class);
        lenient().when(repository.savePosition(any(), any())).thenReturn(1);
        lenient().when(connector.open(any(), any())).thenReturn(store);
        lenient().when(store.getFolder(anyString())).thenReturn(folder);
        lenient().when(folder.getMessageCount()).thenAnswer(i -> onServer.size());
        lenient().when(folder.getMessage(anyInt())).thenAnswer(i -> List.copyOf(onServer.values()).get(i.<Integer>getArgument(0) - 1));
        lenient().when(uids.getUIDValidity()).thenAnswer(i -> uidValidity);
        lenient().when(uids.getUID(any())).thenAnswer(i -> uidOf(i.getArgument(0)));
        lenient().when(uids.getMessagesByUID(anyLong(), anyLong())).thenAnswer(i -> {
            var tail = onServer.tailMap(i.<Long>getArgument(0), true).values();
            // "n:*" restituisce l'ultimo messaggio anche quando n lo supera: lo fanno i server veri (RFC 3501, 6.4.8)
            if (tail.isEmpty() && !onServer.isEmpty()) tail = List.of(onServer.lastEntry().getValue());
            return tail.toArray(Message[]::new);
        });
        lenient().doAnswer(i -> imported.add(uidOf(i.getArgument(1)))).when(importer).importMessage(any(), any());
    }

    private long uidOf(Message m) {
        return onServer.entrySet().stream().filter(e -> e.getValue() == m).map(Map.Entry::getKey).findFirst().orElseThrow();
    }

    private void arrive(long... uids) {
        for (long uid : uids) onServer.put(uid, mock(Message.class));
    }

    private static MailboxConfig box(long lastUid, Long uidValidity) {
        MailboxConfig m = new MailboxConfig();
        m.setLabel("Assistenza");
        m.setLastUid(lastUid);
        m.setUidValidity(uidValidity);
        return m;
    }

    // collegare la casella che si usa da anni non deve aprire un ticket per ogni messaggio già ricevuto
    @Test
    void una_casella_nuova_parte_dalla_fine() throws MessagingException {
        MailboxConfig box = box(0, null);
        arrive(10, 11, 12);

        service.scan(box);
        assertThat(imported).isEmpty();

        arrive(13);
        service.scan(box);
        assertThat(imported).containsExactly(13L);
        assertThat(box.getLastUid()).isEqualTo(13);
    }

    @Test
    void una_casella_nuova_e_vuota_importa_dal_primo_messaggio() throws MessagingException {
        MailboxConfig box = box(0, null);
        service.scan(box);

        arrive(1);
        service.scan(box);

        assertThat(imported).containsExactly(1L);
    }

    // le prime connessioni sbagliate (password, porta) non sono una scansione: la casella è ancora nuova
    @Test
    void una_casella_mai_riuscita_a_collegarsi_e_ancora_nuova() throws MessagingException {
        MailboxConfig box = box(0, null);
        box.setLastScanAt(Instant.now());
        box.setLastError("Utente o password non accettati dal server");
        arrive(10, 11, 12);

        service.scan(box);

        assertThat(imported).isEmpty();
    }

    // UID rinumerati: con lastUid di prima si salterebbe la posta nuova (numeri più bassi)...
    @Test
    void se_il_server_rinumera_gli_uid_la_posta_nuova_arriva() throws MessagingException {
        MailboxConfig box = box(500, 7L);
        uidValidity = 8;
        arrive(1, 2, 3);

        service.scan(box);
        assertThat(imported).isEmpty();

        arrive(4);
        service.scan(box);
        assertThat(imported).containsExactly(4L);
        assertThat(box.getUidValidity()).isEqualTo(8);
    }

    // ... o si reimporterebbe quella vecchia (numeri più alti)
    @Test
    void se_il_server_rinumera_gli_uid_la_posta_vecchia_resta_fuori() throws MessagingException {
        MailboxConfig box = box(2, 7L);
        uidValidity = 8;
        arrive(1, 2, 3, 4, 5);

        service.scan(box);

        assertThat(imported).isEmpty();
        assertThat(box.getLastUid()).isEqualTo(5);
    }

    // le righe di prima non hanno uidValidity: si salva quella di adesso senza muovere la posizione
    @Test
    void una_casella_che_funzionava_gia_mantiene_la_posizione() throws MessagingException {
        MailboxConfig box = box(11, null);
        box.setLastScanAt(Instant.now());
        arrive(10, 11, 12);

        service.scan(box);

        assertThat(imported).containsExactly(12L);
        assertThat(box.getUidValidity()).isEqualTo(7);
    }

    // posizione 0 dopo una scansione riuscita = la cartella era vuota: quello che c'è adesso è tutto nuovo
    @Test
    void una_casella_che_funzionava_gia_ma_era_vuota_non_perde_niente() throws MessagingException {
        MailboxConfig box = box(0, null);
        box.setLastScanAt(Instant.now());
        arrive(1);

        service.scan(box);

        assertThat(imported).containsExactly(1L);
    }

    // la connessione cade mentre si legge il 12: il prossimo giro riparte da lì, senza rifare il ticket dell'11 e senza
    // perdere il 12
    @Test
    void se_cade_la_connessione_si_riprende_dal_messaggio_interrotto() throws Exception {
        MailboxConfig box = box(10, 7L);
        arrive(10, 11, 12, 13);
        doThrow(new FolderClosedException(null, "connessione caduta")).when(importer).importMessage(any(), same(onServer.get(12L)));

        assertThatThrownBy(() -> service.scan(box)).isInstanceOf(FolderClosedException.class);

        assertThat(imported).containsExactly(11L);
        assertThat(box.getLastUid()).isEqualTo(11);
    }

    // un messaggio illeggibile invece si salta: bloccherebbe la coda per sempre
    @Test
    void un_messaggio_illeggibile_non_ferma_gli_altri() throws Exception {
        MailboxConfig box = box(10, 7L);
        arrive(11, 12, 13);
        doThrow(new MessagingException("MIME non valido")).when(importer).importMessage(any(), same(onServer.get(12L)));

        service.scan(box);

        assertThat(imported).containsExactly(11L, 13L);
        assertThat(box.getLastUid()).isEqualTo(13);
    }

    // riavvio a metà di un arretrato: la posizione scritta solo a fine giro rifaceva un ticket per ogni messaggio
    @Test
    void la_posizione_si_salva_a_ogni_messaggio() throws MessagingException {
        MailboxConfig box = box(10, 7L);
        arrive(11, 12, 13);

        service.scan(box);

        verify(repository, times(3)).savePosition(same(box), any());
    }

    @Test
    void se_la_casella_cambia_utente_durante_il_giro_ci_si_ferma() throws MessagingException {
        when(repository.savePosition(any(), any())).thenReturn(0);
        arrive(11, 12);

        service.scan(box(10, 7L));

        assertThat(imported).containsExactly(11L);
    }

    @Test
    void aMailboxAlreadyWaitingIsNotQueuedAgain() {
        MailboxConfig box = box(5, 7L);
        box.setId(java.util.UUID.randomUUID());
        when(repository.findByActiveTrue()).thenReturn(List.of(box));

        service.scanAll();
        service.scanAll();
        assertThat(waiting).hasSize(1);
        // chi mette in coda non legge niente: un server lento non ferma gli altri lavori
        verify(repository, org.mockito.Mockito.never()).tryLock(any(), any(), any());

        waiting.removeFirst().run();
        service.scanAll();
        assertThat(waiting).hasSize(1);
    }

    @Test
    void nothingIsReadWhileOutgoingCommunicationIsPaused() {
        gateOpen = false;
        service.scanAll();
        assertThat(waiting).isEmpty();
    }

    @Test
    void withTheEmailModuleOffNoMailboxIsRead() {
        when(modules.isEnabled("channel_email")).thenReturn(false);

        service.scanAll();

        verifyNoInteractions(repository, connector);
    }
}
