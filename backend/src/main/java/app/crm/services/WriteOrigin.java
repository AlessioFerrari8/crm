package app.crm.services;

// da dove arriva una scrittura. Una persona, una chiave API e un assistente seguono le regole di chi scrive da fuori: niente
// campi di sola lettura, collegamenti solo verso record che possono leggere. Gli altri sono il programma
public enum WriteOrigin {
    USER, API, MCP, WORKFLOW, FORM, PORTAL, MAIL, IMPORT, CARDDAV, SYSTEM;

    boolean fromOutside() {
        return this == USER || this == API || this == MCP;
    }
}
