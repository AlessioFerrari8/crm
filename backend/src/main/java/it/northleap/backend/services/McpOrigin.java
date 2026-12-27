package it.northleap.backend.services;

import java.util.function.Supplier;

// Segna le scritture che arrivano da un tool MCP. Il testo letto dal modello (una mail, un form pubblico) può contenere
// istruzioni di terzi: se scrivere un record bastasse a far partire send_email o send_webhook, sarebbe il modo di portare
// dati fuori dal CRM. RecordsService pubblica gli eventi nello stesso thread, quindi il segno arriva a WorkflowEngine senza
// passare da un parametro in ogni firma
final class McpOrigin {

    private static final ThreadLocal<Boolean> ACTIVE = ThreadLocal.withInitial(() -> false);

    private McpOrigin() { }

    static boolean isActive() {
        return ACTIVE.get();
    }

    static <T> T call(Supplier<T> work) {
        boolean before = ACTIVE.get();
        ACTIVE.set(true);
        try {
            return work.get();
        } finally {
            if (before) ACTIVE.set(true); else ACTIVE.remove();
        }
    }
}
