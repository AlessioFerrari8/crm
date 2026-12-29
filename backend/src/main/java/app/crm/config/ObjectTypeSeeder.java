package app.crm.config;

import app.crm.entities.FieldDef;
import app.crm.entities.FieldType;
import app.crm.entities.ObjectType;
import app.crm.repositories.FieldDefRepository;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.services.PageGeneratorService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Component
@RequiredArgsConstructor
@Order(2)
public class ObjectTypeSeeder implements ApplicationRunner {

    private static FieldSpec f(String key, String label, FieldType type) {
        return FieldSpec.of(key, label, type);
    }

    private static FieldSpec fReq(String key, String label, FieldType type) {
        return FieldSpec.of(key, label, type).asRequired();
    }

    private static FieldSpec fOpts(String key, String label, FieldType type, boolean required, List<Map<String, Object>> options) {
        FieldSpec spec = FieldSpec.choice(key, label, type, options);
        return required ? spec.asRequired() : spec;
    }

    private static FieldSpec fRelation(String key, String label, String target) {
        return FieldSpec.relation(key, label, target);
    }

    // metodo che mappa chiave ed etichetta
    private static Map<String, Object> opt(String value, String label) {
        return Map.of("value", value, "label", label);
    }

    // da quale record, automazione e scadenza nasce un promemoria o un'attività: serve a non crearne due volte lo stesso.
    // Vanno dichiarati, o il validatore li butta via
    private static final List<FieldSpec> SOURCE = List.of(
            f("sourceId", "Record di origine", FieldType.TEXT).asHidden(),
            f("sourceObject", "Tipo di origine", FieldType.TEXT).asHidden(),
            f("sourceWorkflow", "Automazione di origine", FieldType.TEXT).asHidden(),
            f("sourceDue", "Scadenza di origine", FieldType.TEXT).asHidden(),
            f("sourceAction", "Azione di origine", FieldType.TEXT).asHidden());

    private static final List<ObjectSpec> OBJECTS = List.of(
            new ObjectSpec("company", "Azienda", "Aziende", "building", "#0A84FF", List.of(
                    fReq("name", "Nome", FieldType.TEXT),
                    f("vat", "P. IVA", FieldType.TEXT),
                    f("website", "Sito web", FieldType.URL),
                    f("email", "Email", FieldType.EMAIL),
                    f("phone", "Telefono", FieldType.PHONE),
                    f("industry", "Settore", FieldType.TEXT),
                    f("address", "Indirizzo", FieldType.LONGTEXT),
                    // fattura elettronica: non required, le anagrafiche esistenti devono chiaramente continuare a
                    // salvarsi. Cos amanca per fatturare lo dice il generatore, record x record
                    f("taxCode", "Codice fiscale", FieldType.TEXT),
                    f("street", "Via e civico", FieldType.TEXT),
                    f("zipCode", "CAP", FieldType.TEXT),
                    f("city", "Comune", FieldType.TEXT),
                    f("province", "Provincia (sigla)", FieldType.TEXT),
                    f("country", "Nazione (IT, DE...)", FieldType.TEXT),
                    f("sdiCode", "Codice destinatario SDI", FieldType.TEXT),
                    f("pec", "PEC", FieldType.EMAIL),
                    f("iban", "IBAN", FieldType.TEXT),
                    fRelation("paymentMethod", "Modalità di pagamento", "payment_method"),
                    f("notes", "Note", FieldType.LONGTEXT)
            ))
                    .menu("customers", "contacts")
                    .list("name", "vat", "city", "phone", "email", "industry")
                    .section("Dati principali", "name", "vat", "website", "email", "phone", "industry", "notes")
                    .section("Indirizzo", "address", "street", "zipCode", "city", "province", "country")
                    .section("Fatturazione", "taxCode", "sdiCode", "pec", "iban", "paymentMethod"),
            new ObjectSpec("contact", "Contatto", "Contatti", "user", "#2DD4FF", List.of(
                    fReq("firstName", "Nome", FieldType.TEXT),
                    f("lastName", "Cognome", FieldType.TEXT),
                    f("email", "Email", FieldType.EMAIL),
                    f("phone", "Telefono", FieldType.PHONE),
                    f("role", "Ruolo", FieldType.TEXT),
                    fOpts("type", "Tipo", FieldType.SELECT, true,
                            List.of(opt("company", "Aziendale"), opt("private", "Privato"))).startingAt("private"),
                    fRelation("company", "Azienda", "company"),
                    // fattura elettronica: non required, le anagrafiche esistenti devono chiaramente continuare a
                    // salvarsi. Cos amanca per fatturare lo dice il generatore, record x record
                    f("taxCode", "Codice fiscale", FieldType.TEXT),
                    f("street", "Via e civico", FieldType.TEXT),
                    f("zipCode", "CAP", FieldType.TEXT),
                    f("city", "Comune", FieldType.TEXT),
                    f("province", "Provincia (sigla)", FieldType.TEXT),
                    f("country", "Nazione (IT, DE...)", FieldType.TEXT),
                    f("sdiCode", "Codice destinatario SDI", FieldType.TEXT),
                    f("pec", "PEC", FieldType.EMAIL),
                    // GDPR 8.4: consenso con data e provenienza, opt-out definitivo sul contatto
                    f("consentAt", "Consenso marketing il", FieldType.DATETIME),
                    f("consentSource", "Provenienza del consenso", FieldType.TEXT),
                    f("marketingOptOut", "Disiscritto dal marketing", FieldType.BOOLEAN),
                    f("marketingOptOutAt", "Disiscritto il", FieldType.DATETIME),
                    f("mobile", "Cellulare", FieldType.PHONE),
                    f("notes", "Note", FieldType.LONGTEXT)
            ))
                    .menu("customers", "contacts")
                    .list("firstName", "lastName", "company", "role", "email", "phone", "mobile")
                    .section("Dati principali", "firstName", "lastName", "email", "phone", "mobile", "role", "type", "company",
                            "notes")
                    .section("Indirizzo", "street", "zipCode", "city", "province", "country")
                    .section("Fatturazione", "taxCode", "sdiCode", "pec")
                    .section("Marketing", "consentAt", "consentSource", "marketingOptOut", "marketingOptOutAt"),
            new ObjectSpec("lead", "Lead", "Lead", "target", "#F59E0B", List.of(
                    fReq("name", "Nome", FieldType.TEXT),
                    f("email", "Email", FieldType.EMAIL),
                    f("source", "Fonte", FieldType.TEXT),
                    fOpts("status", "Stato", FieldType.STATUS, false, List.of(
                            opt("new", "Nuovo"), opt("contacted", "Contattato"),
                            opt("qualified", "Qualificato"), opt("lost", "Perso"))),
                    f("phone", "Telefono", FieldType.PHONE),
                    fRelation("company", "Azienda", "company")
            ))
                    .menu("customers", "leads").can("party")
                    .list("name", "company", "status", "source", "email", "phone"),
            new ObjectSpec("pipeline", "Pipeline", "Pipeline", "filter", "#8B5CF6", List.of(
                    fReq("name", "Nome", FieldType.TEXT),
                    f("stages", "Fasi", FieldType.JSON)
            ))
                    .menu("other", "leads").offMenu()
                    .list("name"),
            new ObjectSpec("opportunity", "Opportunità", "Opportunità", "trending-up", "#10B981", List.of(
                    fReq("name", "Nome", FieldType.TEXT),
                    f("amount", "Valore", FieldType.CURRENCY),
                    fOpts("stage", "Fase", FieldType.STATUS, false, List.of(
                            opt("prospect", "Prospect"), opt("proposal", "Proposta"),
                            opt("negotiation", "Negoziazione"), opt("won", "Vinta"), opt("lost", "Persa"))),
                    f("closeDate", "Chiusura prevista", FieldType.DATE),
                    fRelation("company", "Azienda", "company"),
                    fRelation("contact", "Contatto", "contact"),
                    f("lostReason", "Motivo della perdita", FieldType.TEXT)
            ))
                    .menu("sales", "leads").can("party")
                    .list("name", "company", "contact", "stage", "amount", "closeDate"),
            new ObjectSpec("quote", "Preventivo", "Preventivi", "file-text", "#0EA5E9", List.of(
                    // NON obbligatorio: lo riempie la numerazione automatica, che gira dopo la
                    // validazione. Required + valore generato dal sistema non stanno insieme
                    f("number", "Numero", FieldType.TEXT),
                    f("total", "Totale", FieldType.CURRENCY),
                    fOpts("status", "Stato", FieldType.STATUS, false, List.of(
                            opt("draft", "Bozza"), opt("sent", "Inviato"),
                            opt("accepted", "Accettato"), opt("rejected", "Rifiutato"),
                            // il preventivo da cui è nata una revisione: vedi QuoteRevisionService
                            opt("superseded", "Superato"))),
                    f("validUntil", "Valido fino", FieldType.DATE),
                    f("subject", "Soggetto", FieldType.TEXT),
                    fRelation("company", "Nome azienda", "company"),
                    fRelation("opportunity", "Nome opportunità", "opportunity"),
                    fRelation("contact", "Nome contatto", "contact"),
                    fRelation("paymentMethod", "Modalità di pagamento", "payment_method"),

                    // meccanismo revisioni, il figlio punta al padre
                    fRelation("previousVersion", "Versione precedente", "quote"),
                    f("quoteDate", "Data preventivo", FieldType.DATE),
                    f("subtotal", "Totale parziale", FieldType.CURRENCY),
                    f("discountTotal", "Sconto", FieldType.CURRENCY),
                    f("shippingCost", "Spese di trasporto", FieldType.CURRENCY),
                    f("vatTotal", "IVA", FieldType.CURRENCY),
                    f("notes", "Note", FieldType.LONGTEXT),
                    f("paymentTerms", "Condizioni di pagamento", FieldType.TEXT),
                    f("billingAddress", "Indirizzo di fatturazione", FieldType.LONGTEXT),
                    f("shippingAddress", "Indirizzo di spedizione", FieldType.LONGTEXT),
                    // accettazione da link. Il token è casuale e non è l'id: revocarlo è riscrivere un campo
                    f("sentAt", "Inviato al cliente il", FieldType.DATETIME),
                    f("acceptedAt", "Accettato il", FieldType.DATETIME),
                    f("acceptNote", "Nota del cliente", FieldType.LONGTEXT),
                    f("acceptIp", "IP di accettazione", FieldType.TEXT),
                    f("acceptToken", "Token del link", FieldType.TEXT)
            ), new NumberingSpec("number", null, true, 0, "-"))
                    .menu("sales", "quotes").can("lines", "party", "printable")
                    .list("number", "company", "contact", "status", "quoteDate", "validUntil", "total")
                    // il link di accettazione è una chiave: chi legge la scheda non deve trovarsela in una colonna
                    .hide("acceptToken", "acceptIp", "previousVersion")
                    .readonly("acceptedAt", "acceptNote", "sentAt", "subtotal", "vatTotal", "total"),
            new ObjectSpec("product", "Prodotto/Servizio", "Prodotti/Servizi", "box", "#6366F1", List.of(
                    fReq("name", "Nome", FieldType.TEXT),
                    f("sku", "SKU", FieldType.TEXT),
                    f("price", "Prezzo", FieldType.CURRENCY),
                    fOpts("kind", "Tipo", FieldType.SELECT, false,
                            List.of(opt("product", "Prodotto"), opt("service", "Servizio"))),
                    f("unit", "Unità di misura", FieldType.TEXT),
                    fRelation("vatRate", "Aliquota IVA", "vat_rate"),
                    f("description", "Descrizione", FieldType.LONGTEXT)
            ))
                    .menu("sales", "base")
                    .list("name", "sku", "kind", "price", "unit"),
            new ObjectSpec("contract", "Contratto", "Contratti", "file-signature", "#0891B2", List.of(
                    fReq("title", "Titolo", FieldType.TEXT),
                    f("value", "Valore", FieldType.CURRENCY),
                    f("startDate", "Inizio", FieldType.DATE),
                    f("endDate", "Fine", FieldType.DATE),
                    fOpts("status", "Stato", FieldType.STATUS, false, List.of(
                            opt("active", "Attivo"), opt("expired", "Scaduto"), opt("terminated", "Risolto"))),
                    fRelation("company", "Azienda", "company"),
                    fRelation("contact", "Contatto", "contact")
            ))
                    .menu("sales", "contracts").can("party")
                    .list("title", "company", "contact", "status", "value", "startDate", "endDate"),
            new ObjectSpec("project", "Progetto", "Progetti", "folder-kanban", "#14B8A6", List.of(
                    fReq("name", "Nome", FieldType.TEXT),
                    fOpts("status", "Stato", FieldType.STATUS, false, List.of(
                            opt("planned", "Pianificato"), opt("active", "In corso"), opt("done", "Completato"))),
                    f("budget", "Budget", FieldType.CURRENCY),
                    f("deadline", "Scadenza", FieldType.DATE),
                    fRelation("company", "Azienda", "company"),
                    fRelation("contact", "Contatto", "contact")
            ))
                    .menu("work", "projects").can("party")
                    .list("name", "company", "contact", "status", "deadline", "budget"),
            new ObjectSpec("task", "Attività", "Attività", "check-square", "#84CC16", List.of(
                    fReq("title", "Titolo", FieldType.TEXT),
                    fOpts("status", "Stato", FieldType.STATUS, false, List.of(
                            opt("todo", "Da fare"), opt("doing", "In corso"), opt("done", "Fatto"))),
                    fOpts("priority", "Priorità", FieldType.SELECT, false, List.of(
                            opt("low", "Bassa"), opt("medium", "Media"), opt("high", "Alta"))).startingAt("medium"),
                    f("dueDate", "Scadenza", FieldType.DATETIME),
                    f("assignee", "Assegnatario", FieldType.USER),
                    f("description", "Descrizione", FieldType.LONGTEXT),
                    fRelation("company", "Azienda", "company"),
                    fRelation("contact", "Contatto", "contact"),
                    fRelation("project", "Progetto", "project"),
                    // ordine nella bacheca: numero con la virgola, così spostarne una non riscrive le altre
                    f("position", "Posizione", FieldType.DECIMAL).asHidden(),
                    f("completedAt", "Completata il", FieldType.DATETIME).asReadonly()
            ))
                    .with(SOURCE)
                    .menu("work", "tasks").can("party", "task")
                    .list("title", "status", "priority", "dueDate", "assignee", "company", "project"),
            new ObjectSpec("ticket", "Ticket", "Ticket", "life-buoy", "#EF4444", List.of(
                    f("subject", "Oggetto", FieldType.TEXT),
                    // numerato "TT643": il titolo resta comunque il soggetto, perché in
                    // TITLE_KEYS subject viene prima di number
                    f("number", "Numero", FieldType.TEXT),
                    f("description", "Descrizione", FieldType.LONGTEXT),
                    fOpts("status", "Stato", FieldType.STATUS, false, List.of(
                            opt("open", "Aperto"), opt("pending", "In attesa"),
                            opt("resolved", "Risolto"), opt("closed", "Chiuso"))),
                    fOpts("priority", "Priorità", FieldType.SELECT, false, List.of(
                            opt("low", "Bassa"), opt("medium", "Media"), opt("high", "Alta"), opt("urgent", "Urgente"))).startingAt("medium"),
                    f("assignee", "Assegnatario", FieldType.USER),
                    fRelation("contact", "Contatto", "contact"),
                    fRelation("company", "Azienda", "company"),
                    // scritti da MailMessageImporter. Senza dichiararli RecordValidator li butta via e threadKey è l'aggancio
                    // delle risposte: senza ogni risposta via mail si perde
                    f("fromEmail", "Email del mittente", FieldType.EMAIL),
                    f("receivedAt", "Ricevuto il", FieldType.DATETIME),
                    f("threadKey", "Codice conversazione", FieldType.TEXT),
                    f("messageId", "Message-Id", FieldType.TEXT)
            ), new NumberingSpec("number", "TT", false, 0, "-"))
                    .menu("work", "support").can("party")
                    .list("number", "subject", "status", "priority", "company", "contact", "assignee")
                    .hide("threadKey", "messageId"),
            new ObjectSpec("document", "Documento", "Documenti", "file", "#64748B", List.of(
                    fReq("name", "Nome", FieldType.TEXT),
                    f("file", "File", FieldType.FILE),
                    f("category", "Categoria", FieldType.TEXT),
                    fRelation("company", "Azienda", "company"),
                    fRelation("contact", "Contatto", "contact")
            ))
                    .menu("other", "documents").can("party")
                    .list("name", "category", "company", "contact", "file"),
            new ObjectSpec("digital_asset", "Asset digitale", "Asset digitali", "image", "#A855F7", List.of(
                    fReq("name", "Nome", FieldType.TEXT),
                    f("file", "File", FieldType.FILE),
                    f("tags", "Tag", FieldType.MULTISELECT)
            ))
                    .menu("other", "documents").offMenu()
                    .list("name", "file", "tags"),
            new ObjectSpec("communication", "Comunicazione", "Comunicazioni", "message-circle", "#22D3EE", List.of(
                    f("subject", "Oggetto", FieldType.TEXT),
                    fOpts("channel", "Canale", FieldType.SELECT, false, List.of(
                            opt("email", "Email"), opt("call", "Chiamata"),
                            opt("meeting", "Meeting"), opt("whatsapp", "WhatsApp"))),
                    f("body", "Contenuto", FieldType.LONGTEXT),
                    f("date", "Data", FieldType.DATETIME),
                    fRelation("company", "Azienda", "company"),
                    fRelation("contact", "Contatto", "contact")
            ))
                    .menu("other", "contacts").offMenu().can("party")
                    .list("subject", "channel", "company", "contact", "date"),
            new ObjectSpec("calendar_event", "Evento", "Eventi", "calendar", "#3B82F6", List.of(
                    fReq("title", "Titolo", FieldType.TEXT),
                    fReq("start", "Inizio", FieldType.DATETIME),
                    f("end", "Fine", FieldType.DATETIME),
                    f("location", "Luogo", FieldType.TEXT),
                    f("externalId", "ID esterno (sync)", FieldType.TEXT),
                    // un evento tutto-il-giorno ha una data, non un istante. start resta la mezzanotte del fuso del workspace
                    // e la UI, con allDay, mostra solo il giorno
                    f("allDay", "Tutto il giorno", FieldType.BOOLEAN),
                    f("description", "Descrizione", FieldType.LONGTEXT),
                    // da quale calendario collegato viene: allo scollegamento si rimuovono tutti insieme
                    f("calendarAccount", "Calendario di origine", FieldType.TEXT),
                    fRelation("company", "Azienda", "company"),
                    fRelation("contact", "Contatto", "contact"),
                    f("assignee", "Assegnatario", FieldType.USER)
            ))
                    .menu("work", "tasks").can("party")
                    .list("title", "start", "end", "location", "company", "contact")
                    .hide("externalId", "calendarAccount"),
            new ObjectSpec("subscription", "Abbonamento", "Abbonamenti", "repeat", "#F97316", List.of(
                    fReq("name", "Nome", FieldType.TEXT),
                    f("amount", "Importo", FieldType.CURRENCY),
                    fOpts("interval", "Frequenza", FieldType.SELECT, false,
                            List.of(opt("monthly", "Mensile"), opt("yearly", "Annuale"))),
                    f("renewalDate", "Rinnovo", FieldType.DATE),
                    fOpts("status", "Stato", FieldType.STATUS, false,
                            List.of(opt("active", "Attivo"), opt("cancelled", "Annullato"))),
                    fRelation("company", "Azienda", "company"),
                    fRelation("contact", "Contatto", "contact")
            ))
                    .menu("sales", "contracts").can("party")
                    .list("name", "company", "contact", "amount", "interval", "renewalDate", "status"),
            new ObjectSpec("invoice", "Fattura", "Fatture", "receipt", "#059669", List.of(
                    // vedi quote: la riempie la numerazione automatica
                    f("number", "Numero", FieldType.TEXT),
                    f("amount", "Importo", FieldType.CURRENCY),
                    fOpts("status", "Stato", FieldType.STATUS, false, List.of(
                            opt("draft", "Bozza"), opt("sent", "Inviata"),
                            opt("paid", "Pagata"), opt("overdue", "Scaduta"))),
                    f("issueDate", "Emissione", FieldType.DATE),
                    f("dueDate", "Scadenza", FieldType.DATE),
                    fRelation("company", "Nome azienda", "company"),
                    // cliente privato. senza azienda si fattura al contatto
                    fRelation("contact", "Contatto (privato)", "contact"),
                    fOpts("documentType", "Tipo documento", FieldType.SELECT, false, List.of(
                            opt("TD01", "Fattura"), opt("TD04", "Nota di credito"))).startingAt("TD01"),
                    fRelation("originalInvoice", "Fattura rettificata", "invoice"),
                    fRelation("salesOrder", "Ordine", "sales_order"),
                    fRelation("paymentMethod", "Modalità di pagamento", "payment_method"),
                    f("shippingCost", "Spese di trasporto", FieldType.CURRENCY),
                    f("subtotal", "Imponibile", FieldType.CURRENCY),
                    // senza questi due RecordValidator li butta via al primo salvataggio dalla UI:
                    // tiene solo le chiavi dichiarate, e writeTotals invece li scrive
                    f("discountTotal", "Sconto", FieldType.CURRENCY),
                    f("total", "Totale", FieldType.CURRENCY),
                    f("vatTotal", "IVA", FieldType.CURRENCY),
                    f("notes", "Note", FieldType.LONGTEXT),
                    f("paymentTerms", "Condizioni di pagamento", FieldType.TEXT),
                    f("billingAddress", "Indirizzo di fatturazione", FieldType.LONGTEXT)
            ), new NumberingSpec("number", "FT", true, 4, "-"))
                    .menu("money", "invoices").can("lines", "party", "printable")
                    .list("number", "company", "contact", "status", "issueDate", "dueDate", "total")
                    // amount è il vecchio importo a mano: il numero che conta è total, calcolato dalle righe
                    .hide("amount")
                    .readonly("subtotal", "vatTotal", "total"),
            new ObjectSpec("payment", "Pagamento", "Pagamenti", "credit-card", "#16A34A", List.of(
                    fReq("amount", "Importo", FieldType.CURRENCY),
                    f("method", "Metodo", FieldType.TEXT),
                    f("date", "Data", FieldType.DATE),
                    fRelation("invoice", "Fattura", "invoice"),
                    fRelation("company", "Azienda", "company"),
                    fRelation("contact", "Contatto", "contact")
            ))
                    .menu("money", "invoices").can("party")
                    .list("date", "amount", "method", "invoice", "company", "contact"),
            new ObjectSpec("reminder", "Promemoria", "Reminder", "bell", "#EAB308", List.of(
                    fReq("title", "Titolo", FieldType.TEXT),
                    fReq("dueAt", "Quando", FieldType.DATETIME),
                    f("done", "Completato", FieldType.BOOLEAN),
                    fRelation("company", "Azienda", "company"),
                    fRelation("contact", "Contatto", "contact")
            ))
                    .with(SOURCE)
                    .menu("work", "tasks").offMenu().can("party")
                    .list("title", "dueAt", "done", "company", "contact"),
            new ObjectSpec("supplier", "Fornitore", "Fornitori", "truck", "#78716C", List.of(
                    fReq("name", "Nome", FieldType.TEXT),
                    f("vat", "P. IVA", FieldType.TEXT),
                    f("email", "Email", FieldType.EMAIL),
                    f("phone", "Telefono", FieldType.PHONE),
                    f("website", "Sito web", FieldType.URL),
                    f("address", "Indirizzo", FieldType.LONGTEXT),
                    f("notes", "Note", FieldType.LONGTEXT),
                    f("taxCode", "Codice fiscale", FieldType.TEXT),
                    f("street", "Via e civico", FieldType.TEXT),
                    f("zipCode", "CAP", FieldType.TEXT),
                    f("city", "Comune", FieldType.TEXT),
                    f("province", "Provincia (sigla)", FieldType.TEXT),
                    f("country", "Nazione (IT, DE...)", FieldType.TEXT),
                    f("sdiCode", "Codice destinatario SDI", FieldType.TEXT),
                    f("pec", "PEC", FieldType.EMAIL),
                    f("iban", "IBAN", FieldType.TEXT)
            ))
                    .menu("customers", "suppliers")
                    .list("name", "vat", "city", "phone", "email"),
            new ObjectSpec("sales_order", "Ordine di vendita", "Ordini di vendita", "clipboard-list", "#0284C7", List.of(
                    f("subject", "Soggetto", FieldType.TEXT),
                    f("number", "Ordine n.", FieldType.TEXT),
                    fRelation("company", "Nome Azienda", "company"),
                    fRelation("contact", "Nome Contatto", "contact"),
                    // link della conversione: da quale preventivo nasce quest'ordine
                    fRelation("quote", "Nome preventivo", "quote"),
                    fOpts("status", "Stato", FieldType.STATUS, true, List.of(
                        opt("created", "Creato"), opt("confirmed", "Confermato"),
                        opt("shipped", "Spedito"), opt("closed", "Chiuso"),
                        opt("cancelled", "Annullato"))),
                    f("orderDate", "Data ordine", FieldType.DATE),
                    fRelation("paymentMethod", "Modalità di pagamento", "payment_method"),
                    // totali persistiti, ricalcolati dal service delle righe
                    // devono essere colonne di lista filtrabili e ordinabili
                    f("subtotal", "Sub totale", FieldType.CURRENCY),
                    f("shippingCost", "Spese di trasporto", FieldType.CURRENCY),
                    f("discountTotal", "Sconto", FieldType.CURRENCY),
                    f("vatTotal", "IVA", FieldType.CURRENCY),
                    f("total", "Totale", FieldType.CURRENCY),
                    f("notes", "Note", FieldType.LONGTEXT),
                    f("paymentTerms", "Condizioni di pagamento", FieldType.TEXT),
                    f("billingAddress", "Indirizzo di fatturazione", FieldType.LONGTEXT),
                    f("shippingAddress", "Indirizzo di spedizione", FieldType.LONGTEXT)
            ))
                    .menu("sales", "quotes").can("lines", "party", "printable")
                    .list("number", "subject", "company", "contact", "status", "orderDate", "total"),
            new ObjectSpec("delivery_note", "DDT", "DDT", "package-check", "#7C3AED", List.of(
                    f("subject", "Soggetto", FieldType.TEXT),
                    f("number", "DDT n.", FieldType.TEXT),
                    fRelation("company", "Nome Azienda", "company"),
                    fRelation("salesOrder", "Ordine di riferimento", "sales_order"),
                    f("date", "Data", FieldType.DATE),
                    fOpts("status", "Stato", FieldType.STATUS, false, List.of(
                            opt("draft", "Bozza"), opt("shipped", "Spedito"), opt("delivered", "Consegnato"))),
                    f("carrier", "Vettore", FieldType.TEXT),
                    f("shippingCost", "Spese di trasporto", FieldType.CURRENCY),
                    f("packages", "Colli", FieldType.INTEGER),
                    f("weight", "Peso (kg)", FieldType.DECIMAL),
                    f("notes", "Note", FieldType.LONGTEXT),
                    f("paymentTerms", "Condizioni di pagamento", FieldType.TEXT),
                    f("shippingAddress", "Indirizzo di spedizione", FieldType.LONGTEXT),
                    f("reason", "Causale trasporto", FieldType.TEXT),
                    fRelation("contact", "Contatto", "contact")
            ))
                    .menu("stock", "stock").can("lines", "party", "printable")
                    .list("number", "company", "contact", "salesOrder", "status", "date", "carrier"),
            new ObjectSpec("visit_report", "Report visita", "Report visite", "map-pin", "#D97706", List.of(
                    f("subject", "Oggetto", FieldType.TEXT),
                    fRelation("company", "Azienda", "company"),
                    fRelation("contact", "Contatto", "contact"),
                    f("date", "Data visita", FieldType.DATE),
                    f("outcome", "Esito", FieldType.LONGTEXT),
                    f("nextStep", "Prossimo passo", FieldType.TEXT),
                    f("assignee", "Assegnato a", FieldType.USER)
            ))
                    .menu("work", "service").can("party")
                    .list("subject", "company", "contact", "date", "assignee", "nextStep"),

            // INVENTARIO, tabelle di configurazione
            new ObjectSpec("vat_rate", "Aliquota IVA", "Aliquote IVA", "percent", "#DC2626", List.of(
                    fReq("name", "Nome", FieldType.TEXT),
                    fReq("rate", "Aliquota %", FieldType.PERCENT),
                    // per le operazioni non imponibili/esenti serve la natura ai fini di SDI
                    f("sdiNature", "Natura SDI", FieldType.TEXT),
                    f("isDefault", "Predefinita", FieldType.BOOLEAN)
            ))
                    .menu("money", "base").offMenu()
                    .list("name", "rate", "sdiNature", "isDefault"),
            new ObjectSpec("payment_method", "Modalità di pagamento", "Modalità di pagamento", "wallet", "#0F766E", List.of(
                    fReq("name", "Nome", FieldType.TEXT),
                    f("days", "Giorni", FieldType.INTEGER),
                    f("sdiCode", "Codice SDI", FieldType.TEXT),
                    f("notes", "Note", FieldType.LONGTEXT)
            ))
                    .menu("money", "base").offMenu()
                    .list("name", "days", "sdiCode"),
            new ObjectSpec("price_book", "Listino", "Listini", "list-ordered", "#4F46E5", List.of(
                    fReq("name", "Nome", FieldType.TEXT),
                    f("currency", "Valuta", FieldType.TEXT),
                    f("validFrom", "Valido da", FieldType.DATE),
                    f("validTo", "Valido fino a", FieldType.DATE),
                    f("isDefault", "Predefinito", FieldType.BOOLEAN)
            ))
                    .menu("sales", "quotes")
                    .list("name", "currency", "validFrom", "validTo", "isDefault"),
            // riga di listino: prezzo di un articolo dentro un listino
            // è una tabella ponte, ma i suoi campi sono tutti scalari (regge bene come RECORD)
            new ObjectSpec("price_book_item", "Riga di listino", "Righe di listino", "tag", "#4338CA", List.of(
                    fRelation("priceBook", "Listino", "price_book"),
                    fRelation("product", "Articolo", "product"),
                    fReq("price", "Prezzo", FieldType.CURRENCY),
                    f("minQuantity", "Quantità minima", FieldType.DECIMAL)
            ))
                    .menu("sales", "quotes").offMenu()
                    .list("priceBook", "product", "price", "minQuantity"),

            // supporto
            new ObjectSpec("service_contract", "Contratto di servizio", "Contratti di servizio", "shield-check", "#0369A1", List.of(
                    f("subject", "Oggetto", FieldType.TEXT),
                    fRelation("company", "Azienda", "company"),
                    f("startDate", "Inizio", FieldType.DATE),
                    f("endDate", "Fine", FieldType.DATE),
                    fOpts("status", "Stato", FieldType.STATUS, false, List.of(
                            opt("active", "In corso"), opt("expiring", "In scadenza"),
                            opt("expired", "Scaduto"), opt("terminated", "Risolto"))),
                    fOpts("slaType", "Tipo SLA", FieldType.SELECT, false, List.of(
                            opt("hours", "Ore"), opt("incidents", "Numero interventi"), opt("none", "Nessuno"))),
                    f("slaHours", "Ore SLA", FieldType.DECIMAL),
                    f("usedHours", "Ore consumate", FieldType.DECIMAL),
                    f("responseHours", "Tempo di risposta (h)", FieldType.DECIMAL),
                    f("value", "Valore", FieldType.CURRENCY),
                    fRelation("contact", "Contatto", "contact")
            ))
                    .menu("work", "support").can("party")
                    .list("subject", "company", "status", "slaType", "startDate", "endDate", "value"),
            new ObjectSpec("asset", "Asset", "Asset", "cpu", "#475569", List.of(
                    fReq("name", "Nome", FieldType.TEXT),
                    fRelation("company", "Cliente", "company"),
                    fRelation("product", "Articolo", "product"),
                    f("serial", "Numero di serie", FieldType.TEXT),
                    f("installedAt", "Installato il", FieldType.DATE),
                    f("warrantyUntil", "Garanzia fino a", FieldType.DATE),
                    fOpts("status", "Stato", FieldType.STATUS, false, List.of(
                            opt("active", "Attivo"), opt("maintenance", "In manutenzione"), opt("dismissed", "Dismesso"))),
                    fRelation("contact", "Contatto", "contact")
            ))
                    .menu("work", "service").can("party")
                    .list("name", "company", "product", "serial", "status", "warrantyUntil"),

            // progetti
            new ObjectSpec("project_task", "Compito di progetto", "Compiti di progetto", "list-checks", "#0D9488", List.of(
                    fReq("title", "Titolo", FieldType.TEXT),
                    fRelation("project", "Progetto", "project"),
                    fOpts("status", "Stato", FieldType.STATUS, false, List.of(
                            opt("todo", "Da fare"), opt("doing", "In corso"),
                            opt("blocked", "Bloccato"), opt("done", "Fatto"))),
                    f("assignee", "Assegnatario", FieldType.USER),
                    f("startDate", "Inizio", FieldType.DATE),
                    f("dueDate", "Scadenza", FieldType.DATE),
                    f("estimatedHours", "Ore stimate", FieldType.DECIMAL),
                    f("progress", "Avanzamento", FieldType.PERCENT)
            ))
                    .menu("work", "projects").can("task")
                    .list("title", "project", "status", "assignee", "dueDate", "progress"),
            new ObjectSpec("project_template", "Template progettuale", "Templates progettuali", "layout-template", "#059669", List.of(
                    fReq("name", "Nome", FieldType.TEXT),
                    f("description", "Descrizione", FieldType.LONGTEXT),
                    // elenco dei compiti da istanziare: [{title, offsetDays, estimatedHours}]
                    f("tasks", "Compiti", FieldType.JSON)
            ))
                    .menu("work", "projects").offMenu()
                    .list("name", "description"),
            new ObjectSpec("time_entry", "Time tracker", "Time tracker", "timer", "#CA8A04", List.of(
                    fReq("description", "Descrizione", FieldType.TEXT),
                    f("user", "Utente", FieldType.USER),
                    fReq("date", "Data", FieldType.DATE),
                    fReq("hours", "Ore", FieldType.DECIMAL),
                    fOpts("billable", "Fatturabile", FieldType.SELECT, false, List.of(
                            opt("yes", "Si'"), opt("no", "No"))),
                    f("hourlyRate", "Tariffa oraria", FieldType.CURRENCY),
                    fRelation("project", "Progetto", "project"),
                    fRelation("ticket", "Ticket", "ticket")
            ))
                    .menu("other", "projects").offMenu()
                    .list("date", "user", "description", "hours", "billable", "project", "ticket"),

            // marketing
            new ObjectSpec("marketing_list", "Lista marketing", "Liste marketing", "users", "#DB2777", List.of(
                    fReq("name", "Nome", FieldType.TEXT),
                    f("description", "Descrizione", FieldType.LONGTEXT),
                    fOpts("kind", "Tipo", FieldType.SELECT, false, List.of(
                            opt("static", "Statica"), opt("dynamic", "Dinamica"))),
                    // per le liste dinamiche: lo stesso JSON dei filtri del Filter Builder
                    f("filter", "Filtro", FieldType.JSON)
            ))
                    .menu("other", "marketing").offMenu()
                    .list("name", "kind", "description"),
            new ObjectSpec("email_template", "Modello email", "Modelli email", "mail", "#BE185D", List.of(
                    fReq("name", "Nome", FieldType.TEXT),
                    f("subject", "Oggetto", FieldType.TEXT),
                    f("body", "Corpo", FieldType.RICHTEXT),
                    f("objectKey", "Modulo di riferimento", FieldType.TEXT)
            ))
                    .menu("other", "base").offMenu()
                    .list("name", "subject", "objectKey"),
            new ObjectSpec("campaign", "Campagna", "Campagne", "megaphone", "#E11D48", List.of(
                    fReq("name", "Nome", FieldType.TEXT),
                    fOpts("channel", "Canale", FieldType.SELECT, false, List.of(
                            opt("email", "Email"), opt("telemarketing", "Telemarketing"))),
                    fOpts("status", "Stato", FieldType.STATUS, false, List.of(
                            opt("draft", "Bozza"), opt("scheduled", "Programmata"),
                            opt("sending", "In invio"), opt("sent", "Inviata"), opt("cancelled", "Annullata"))),
                    fRelation("list", "Lista marketing", "marketing_list"),
                    fRelation("template", "Modello Email", "email_template"),
                    f("scheduledAt", "Programmata per", FieldType.DATETIME),
                    f("budget", "Budget", FieldType.CURRENCY),
                    // contatori aggiornati dal motore di invio (blocco campagne, non ora)
                    f("sentCount", "Inviate", FieldType.INTEGER),
                    f("openCount", "Aperture", FieldType.INTEGER),
                    f("clickCount", "Click", FieldType.INTEGER)
            ))
                    .menu("other", "marketing").offMenu()
                    .list("name", "channel", "status", "scheduledAt", "sentCount", "openCount", "clickCount"),
            new ObjectSpec("goal", "Obiettivo", "Obiettivi", "flag", "#9333EA", List.of(
                    fReq("name", "Nome", FieldType.TEXT),
                    f("owner", "Responsabile", FieldType.USER),
                    fOpts("metric", "Metrica", FieldType.SELECT, false, List.of(
                            opt("revenue", "Fatturato"), opt("opportunities", "Opportunita'"),
                            opt("leads", "Lead"), opt("custom", "Personalizzata"))),
                    f("target", "Obiettivo", FieldType.DECIMAL),
                    f("current", "Attuale", FieldType.DECIMAL),
                    f("periodStart", "Da", FieldType.DATE),
                    f("periodEnd", "A", FieldType.DATE)
            ))
                    .menu("other", "reports").offMenu()
                    .list("name", "owner", "metric", "target", "current", "periodEnd")

    );


    // inject
    private final ObjectTypeRepository objectTypeRepository;
    private final FieldDefRepository fieldDefRepository;
    private final PageGeneratorService pageGeneratorService;
    private final SeedLedger ledger;
    private final ObjectProvider<SeedContribution> contributions;

    // logger
    private static final Logger log = LoggerFactory.getLogger(ObjectTypeSeeder.class);

    // la lista qui sopra più quello che portano le altre funzioni
    public List<ObjectSpec> specs() {
        Map<String, ObjectSpec> specs = new LinkedHashMap<>();
        OBJECTS.forEach(o -> specs.put(o.key(), o));
        contributions.orderedStream().forEach(c -> c.types().forEach(o -> {
            if (specs.putIfAbsent(o.key(), o) != null) throw new IllegalStateException("Type seeded twice: " + o.key());
        }));
        contributions.orderedStream().forEach(c -> c.fields().forEach((key, fields) -> {
            if (specs.computeIfPresent(key, (k, o) -> o.with(fields)) == null) {
                throw new IllegalStateException("Fields for an unknown type: " + key);
            }
        }));
        return List.copyOf(specs.values());
    }

    // seeder idempotente: allinea il DB alla lista, senza mai distruggere niente
    // - ObjectType assente -> lo crea con le sue pagine
    // - ObjectType presente -> nome, icona e colore seguono il seed solo finché l'utente non li cambia
    // - campo mai creato su un tipo presente -> aggiunto in coda. Se era già stato creato e non c'è più l'ha tolto
    //   l'utente, e non torna
    // In questo modo il seed vale anche su database già popolati, che è il caso normale.
    @Override
    public void run(ApplicationArguments args) {
        Set<String> seeded = ledger.keys();
        for (ObjectSpec spec : specs()) {
            ObjectType obj = objectTypeRepository.findByKey(spec.key()).orElse(null);
            boolean isNew = obj == null;

            if (isNew) {
                obj = new ObjectType();
                obj.setKey(spec.key());
                obj.setSystem(true);
                // in coda ai tipi già presenti, non a indice fisso: così l'ordine
                // scelto dall'utente sui tipi esistenti non si scombina
                obj.setSortOrder((int) objectTypeRepository.count());
            }
            if (align(obj, spec, isNew)) {
                objectTypeRepository.save(obj);
            }

            Map<String, FieldDef> existing = fieldDefRepository.findByObjectTypeId(obj.getId())
                    .stream().collect(Collectors.toMap(FieldDef::getKey, Function.identity()));
            repairThreadKey(spec, existing);
            addFields(obj, spec, existing, seeded);

            // le pagine si generano solo per i tipi nuovi: rigenerarle su un tipo esistente
            // sovrascriverebbe il layout che l'utente ha sistemato a mano
            if (isNew) {
                pageGeneratorService.generate(obj.getId(), true);
            }
        }
        contributions.orderedStream().forEach(c -> c.options().forEach(this::addOptions));
    }

    private void addOptions(String target, List<Map<String, Object>> options) {
        String[] path = target.split("\\.");
        FieldDef field = path.length != 2 ? null : objectTypeRepository.findByKey(path[0])
                .flatMap(t -> fieldDefRepository.findByObjectType_IdAndKey(t.getId(), path[1])).orElse(null);
        // l'ha tolto l'utente, oppure non ha un elenco chiuso e accetta già tutto
        if (field == null || field.getOptions() == null || field.getOptions().isEmpty()) return;
        for (Map<String, Object> option : options) {
            Object value = option.get("value");
            ledger.once(SeedLedger.option(path[0], path[1], String.valueOf(value)), () -> {
                if (field.getOptions().stream().anyMatch(o -> value.equals(o.get("value")))) return;
                List<Map<String, Object>> all = new ArrayList<>(field.getOptions());
                all.add(option);
                field.setOptions(all);
                fieldDefRepository.save(field);
                log.info("seed: added option {} to {}", value, target);
            });
        }
    }

    // true se c'è qualcosa da salvare
    private boolean align(ObjectType obj, ObjectSpec spec, boolean isNew) {
        boolean changed = isNew;

        if (!spec.seedHash().equals(obj.getSeedHash())) {
            String current = ObjectSpec.seedHash(obj.getLabel(), obj.getPluralLabel(), obj.getIcon(), obj.getColor());
            if (isNew || current.equals(obj.getSeedHash())) {
                obj.setLabel(spec.label());
                obj.setPluralLabel(spec.plural());
                obj.setIcon(spec.icon());
                obj.setColor(spec.color());
            }
            obj.setSeedHash(spec.seedHash());
            changed = true;
        }

        // colonne nate dopo i tipi: null vuol dire che nessuno le ha ancora scritte
        if (obj.getNavGroup() == null) {
            obj.setNavGroup(spec.navGroup());
            obj.setMenuVisible(spec.menuVisible());
            changed = true;
        }
        // il modulo di un tipo di serie lo decide il programma, l'utente non lo può cambiare
        if (spec.moduleKey() != null && !spec.moduleKey().equals(obj.getModuleKey())) {
            obj.setModuleKey(spec.moduleKey());
            changed = true;
        }
        if (obj.getCapabilities() == null) {
            obj.setCapabilities(spec.capabilities());
            changed = true;
        }

        // la numerazione si accende solo se il tipo non ne ha già una: come per label e
        // icona, una configurazione fatta a mano dall'utente non va sovrascritta. La
        // condizione sul null serve anche ai tipi creati prima che il blocco 5 esistesse,
        // che altrimenti resterebbero senza numerazione per sempre
        if (spec.numbering() != null && obj.getNumberingField() == null) {
            NumberingSpec n = spec.numbering();
            obj.setNumberingField(n.field());
            obj.setNumberingPrefix(n.prefix());
            obj.setNumberingUseYear(n.useYear());
            obj.setNumberingPadding(n.padding());
            obj.setNumberingSeparator(n.separator());
            log.info("seed: numbering enabled on {} ({})", spec.key(), n.field());
            changed = true;
        }
        return changed;
    }

    // threadKey e' nato DATETIME per errore: dove e' gia' stato creato cosi', ogni mail in arrivo
    // falliva la validazione ("data non valida") e non diventava un ticket. Si corregge solo quel
    // campo: i tipi cambiati a mano dall'utente sugli altri campi non si toccano
    private void repairThreadKey(ObjectSpec spec, Map<String, FieldDef> existing) {
        FieldDef threadKey = spec.key().equals("ticket") ? existing.get("threadKey") : null;
        if (threadKey == null || threadKey.getType() != FieldType.DATETIME) return;
        threadKey.setType(FieldType.TEXT);
        fieldDefRepository.save(threadKey);
        log.info("seed: ticket.threadKey DATETIME -> TEXT");
    }

    private void addFields(ObjectType obj, ObjectSpec spec, Map<String, FieldDef> existing, Set<String> seeded) {
        // chi ha scelto le proprie colonne non se ne ritrova di nuove
        boolean ownColumns = spec.fields().stream().filter(f -> existing.containsKey(f.key()))
                .anyMatch(f -> existing.get(f.key()).isShowInList() != f.showInList());
        int order = existing.values().stream().mapToInt(FieldDef::getSortOrder).max().orElse(-1) + 1;
        for (FieldSpec field : spec.fields()) {
            String item = SeedLedger.field(spec.key(), field.key());
            if (seeded.contains(item)) continue;
            if (existing.containsKey(field.key())) {
                ledger.add(item);
                continue;
            }
            FieldDef row = field.toFieldDef(obj, order++);
            if (ownColumns) row.setShowInList(false);
            ledger.once(item, () -> fieldDefRepository.save(row));
            log.info("seed: added field {}.{}", spec.key(), field.key());
        }
    }

}
