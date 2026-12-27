package app.crm.modules;

import app.crm.dtos.ObjectTypeView;
import app.crm.entities.ObjectType;
import app.crm.exceptions.ApiException;
import app.crm.i18n.Messages;
import app.crm.i18n.RequestLanguage;
import app.crm.repositories.ObjectTypeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

// Cosa è acceso e cosa no. Lo chiede ogni richiesta, quindi sta in memoria e si rilegge solo dopo una modifica.
// Un tipo creato dall'utente non appartiene a nessun modulo: lo spegne solo il suo interruttore
@Service
@RequiredArgsConstructor
public class ModuleService {

    private final AppModuleRepository modules;
    private final ObjectTypeRepository objectTypes;
    private final Messages messages;
    private final RequestLanguage language;

    private ModuleState state;
    private long version;

    public boolean isEnabled(String key) {
        return !state().offModules().contains(key);
    }

    // il tipo è acceso e lo è anche il suo modulo. Una chiave che non esiste non è spenta: risponde chi la cerca
    public boolean isTypeEnabled(String objectKey) {
        return !state().offTypes().contains(objectKey);
    }

    public List<String> disabledKeys() {
        return state().offModules().stream().sorted().toList();
    }

    public void assertEnabled(String key) {
        if (!isEnabled(key)) throw off(name(key));
    }

    public void assertTypeEnabled(String objectKey) {
        if (isTypeEnabled(objectKey)) return;
        ObjectType type = objectTypes.findByKey(objectKey).orElseThrow();
        throw off(type.getModuleKey() != null && !isEnabled(type.getModuleKey())
                ? name(type.getModuleKey()) : ObjectTypeView.pluralLabel(type, language.current()));
    }

    public String name(String key) {
        return messages.text("MODULE_NAME_" + key, Map.of(), language.current());
    }

    // una frase su cosa ci si fa
    String about(String key) {
        return messages.text("MODULE_ABOUT_" + key, Map.of(), language.current());
    }

    private static ApiException off(String name) {
        return new ApiException(HttpStatus.NOT_FOUND, "MODULE_OFF", Map.of("module", name));
    }

    // subito per chi sta scrivendo, e di nuovo a transazione finita: nel frattempo un'altra richiesta può aver riletto
    // i valori di prima
    public void refresh() {
        forget();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    forget();
                }
            });
        }
    }

    // un lavoro partito durante l'avvio può aver letto prima che i seeder scrivessero i tipi
    @EventListener(ApplicationReadyEvent.class)
    synchronized void forget() {
        state = null;
        version++;
    }

    // la lettura sta fuori dal blocco: chi aspetta tiene già una connessione, e tutte in attesa fermerebbero il server
    private ModuleState state() {
        long before;
        synchronized (this) {
            if (state != null) return state;
            before = version;
        }
        Set<String> switchedOff = modules.findAll().stream().filter(m -> !m.isEnabled()).map(AppModule::getKey)
                .collect(Collectors.toSet());
        ModuleState loaded = ModuleState.of(switchedOff, objectTypes.findSwitches());
        synchronized (this) {
            if (before == version) state = loaded;
        }
        return loaded;
    }
}
