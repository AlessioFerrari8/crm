package app.crm.modules;

import app.crm.config.ObjectSpec;
import app.crm.config.ObjectTypeSeeder;
import app.crm.dtos.ObjectTypeView;
import app.crm.dtos.UpdateWorkspaceDto;
import app.crm.entities.ObjectType;
import app.crm.entities.Workspace;
import app.crm.exceptions.ApiException;
import app.crm.i18n.Messages;
import app.crm.i18n.RequestLanguage;
import app.crm.repositories.DocumentSequenceRepository;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.WorkspaceRepository;
import app.crm.security.Actor;
import app.crm.services.AuditService;
import app.crm.services.DocumentNumberService;
import app.crm.services.ItalianVat;
import app.crm.services.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

// La configurazione guidata di un'installazione nuova, e "Semplifica il menu" per quelle già in uso: dal mestiere e da due
// risposte propone moduli, menu e nomi, e scrive tutto insieme o niente
@Service
@RequiredArgsConstructor
public class SetupService {

    private static final String FLAT_RATE = "RF19";

    private final WorkspaceRepository workspaces;
    private final WorkspaceService workspaceService;
    private final ObjectTypeRepository objectTypes;
    private final ModuleSwitchService switches;
    private final MenuService menuService;
    private final DocumentNumberService numbers;
    private final DocumentSequenceRepository sequences;
    private final AuditService auditService;
    private final ObjectProvider<ModuleReady> ready;
    private final ObjectTypeSeeder seeder;
    private final Messages messages;
    private final RequestLanguage language;

    // com'era prima di "Semplifica il menu". Solo l'ultima volta, come per i moduli
    private volatile Undo undo;

    private record Undo(String token, Instant expiresAt, String modulesToken, String trade, List<String> menu,
                        List<TypeNames> names) {
    }

    private record TypeNames(String type, String label, String pluralLabel, Map<String, Map<String, String>> labels) {
    }

    // undoToken vale fino a undoExpiresAt
    public record Simplified(String undoToken, Instant undoExpiresAt) {
    }

    public SetupStatus status() {
        Workspace w = workspaces.findTopByOrderByCreatedAtAsc().orElseThrow(SetupService::noWorkspace);
        return new SetupStatus(w.getSetupDoneAt() != null, w.getTrade(),
                new SetupStatus.Company(w.getName(), w.getVatNumber(), w.getCity(), w.getFiscalRegime()),
                TradePresets.ALL.stream().map(t -> new SetupStatus.Trade(t.key(),
                        messages.text("TRADE_NAME_" + t.key(), Map.of(), language.current()))).toList(),
                isReady("professional_invoices"), isReady("sample_data"), numbers.view(invoiceType()));
    }

    public SetupProposal propose(SetupAnswers answers) {
        TradePreset trade = trade(answers);
        Workspace workspace = workspaces.findTopByOrderByCreatedAtAsc().orElseThrow(SetupService::noWorkspace);
        List<ModuleView> modules = switches.list();
        Set<String> on = modulesOn(answers, trade, workspace, modules);

        List<SetupProposal.Rename> names = new ArrayList<>();
        Map<String, String> plurals = new HashMap<>();
        Map<String, ObjectSpec> defaults = seeder.specs().stream().collect(Collectors.toMap(ObjectSpec::key, s -> s));
        for (ObjectType type : named(trade)) {
            Map<String, String> after = trade.names().get(type.getKey()).get(language.current());
            plurals.put(type.getKey(), after.get("many"));
            SetupProposal.Names before = new SetupProposal.Names(ObjectTypeView.label(type, language.current()),
                    ObjectTypeView.pluralLabel(type, language.current()));
            boolean custom = !isSeriesName(type.getKey(), before, defaults.get(type.getKey()));
            names.add(new SetupProposal.Rename(type.getKey(), before,
                    new SetupProposal.Names(after.get("one"), after.get("many")), custom));
        }
        Set<String> off = BuiltinModules.ALL.stream().map(BuiltinModule::key).filter(k -> !on.contains(k))
                .collect(Collectors.toSet());
        return new SetupProposal(modules, modules.stream().map(ModuleView::key).filter(on::contains).toList(), names,
                menuService.view(trade.menu(), ModuleState.of(off, objectTypes.findSwitches()), plurals),
                invoicesNotManaged(trade, regime(answers, workspace)));
    }

    // Si può mandare più volte, anche a pezzi: finisce quando c'è il mestiere
    @Transactional
    public void run(Actor actor, SetupAnswers answers, String ip) {
        Workspace workspace = workspaces.findForUpdate().orElseThrow(SetupService::noWorkspace);
        if (workspace.getSetupDoneAt() != null) throw new ApiException(HttpStatus.CONFLICT, "SETUP_DONE");
        if (answers.company() != null) save(answers.company());
        if (answers.lastInvoice() != null) {
            numbers.startFrom(actor, invoiceType(), answers.lastInvoice() + 1L, ip);
        }
        if (answers.trade() == null) return;

        TradePreset trade = trade(answers);
        Set<String> on = modulesOn(answers, trade, workspace, switches.list());
        Map<String, Boolean> target = new HashMap<>();
        for (BuiltinModule module : BuiltinModules.ALL) {
            // uno che comparirà con un aggiornamento nasce come per tutte le installazioni nuove, gli incassi con le fatture
            boolean enabled = switches.isShown(module) ? on.contains(module.key())
                    : "payments".equals(module.key()) ? on.contains("invoices") : module.onAtStart();
            if (!module.alwaysOn()) target.put(module.key(), enabled);
        }
        switches.apply(actor, target, ip);
        named(trade).forEach(type -> rename(type, trade.names().get(type.getKey())));
        workspace.setTrade(trade.key());
        workspace.setMenu(trade.menu());
        workspace.setSetupDoneAt(Instant.now());
        auditService.log(actor, "setup", "workspace", workspace.getId().toString(), Map.of("trade", trade.key()), ip);
    }

    @Transactional
    public Simplified simplify(Actor actor, SetupAnswers answers, String ip) {
        Workspace workspace = workspaces.findForUpdate().orElseThrow(SetupService::noWorkspace);
        TradePreset trade = trade(answers);
        Set<String> on = modulesOn(answers, trade, workspace, switches.list());
        List<ObjectType> toRename = Boolean.TRUE.equals(answers.names()) ? chosenTypes(answers, trade) : List.of();
        Map<String, Boolean> target = new HashMap<>();
        BuiltinModules.ALL.stream().filter(m -> !m.alwaysOn() && switches.isShown(m))
                .forEach(m -> target.put(m.key(), on.contains(m.key())));
        ModuleChange change = switches.apply(actor, target, ip);

        List<TypeNames> before = new ArrayList<>();
        for (ObjectType type : toRename) {
            before.add(new TypeNames(type.getKey(), type.getLabel(), type.getPluralLabel(), type.getLabels()));
            rename(type, trade.names().get(type.getKey()));
        }
        Undo next = new Undo(UUID.randomUUID().toString(), Instant.now().plus(ModuleSwitchService.UNDO_TIME),
                change.undoToken(), workspace.getTrade(), workspace.getMenu(), before);
        workspace.setTrade(trade.key());
        workspace.setMenu(trade.menu());
        auditService.log(actor, "simplify", "workspace", workspace.getId().toString(), Map.of("trade", trade.key()), ip);
        remember(next);
        return new Simplified(next.token(), next.expiresAt());
    }

    @Transactional
    public void undo(Actor actor, String token, String ip) {
        Workspace workspace = workspaces.findForUpdate().orElseThrow(SetupService::noWorkspace);
        Undo last = undo;
        if (last == null || !last.token().equals(token) || Instant.now().isAfter(last.expiresAt())) {
            throw new ApiException(HttpStatus.GONE, "MODULE_UNDO_EXPIRED");
        }
        if (last.modulesToken() != null) switches.undo(actor, last.modulesToken(), ip);
        for (TypeNames names : last.names()) {
            ObjectType type = objectTypes.findByKey(names.type()).orElseThrow();
            type.setLabel(names.label());
            type.setPluralLabel(names.pluralLabel());
            type.setLabels(names.labels());
        }
        workspace.setTrade(last.trade());
        workspace.setMenu(last.menu());
        auditService.log(actor, "undo_simplify", "workspace", workspace.getId().toString(), null, ip);
        remember(null);
    }

    private void remember(Undo next) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                undo = next;
            }
        });
    }

    // quelli spuntati, o quelli che servono al mestiere più quelli che hanno già dentro qualcosa. Sempre con i moduli di
    // cui hanno bisogno
    private Set<String> modulesOn(SetupAnswers answers, TradePreset trade, Workspace workspace, List<ModuleView> modules) {
        Map<String, ModuleView> shown = modules.stream().collect(Collectors.toMap(ModuleView::key, m -> m));
        Collection<String> wanted = answers.modules();
        if (wanted == null) {
            wanted = new HashSet<>(trade.modules());
            if ("yes".equals(answers.invoicing()) && !invoicesNotManaged(trade, regime(answers, workspace))) {
                wanted.addAll(List.of("invoices", "payments", "suppliers"));
            }
            if (Boolean.TRUE.equals(answers.stock())) wanted.add("stock");
            for (ModuleView module : modules) {
                if (module.onAtStart() || module.enabled() && module.records() > 0) wanted.add(module.key());
                // chi ha impostato la numerazione le fatture le fa, anche se qui non ne ha ancora
                if ("invoices".equals(module.key()) && module.enabled() && sequences.existsByObjectKey("invoice")) {
                    wanted.add(module.key());
                }
            }
            wanted.retainAll(shown.keySet());
        }
        Set<String> on = new HashSet<>(Set.of(BuiltinModules.BASE));
        modules.stream().filter(ModuleView::alwaysOn).forEach(m -> on.add(m.key()));
        for (String key : wanted) {
            if (!shown.containsKey(key)) {
                throw new ApiException(HttpStatus.NOT_FOUND, "MODULE_NOT_FOUND", Map.of("key", key));
            }
            addWithRequired(key, on);
        }
        return on;
    }

    private static void addWithRequired(String key, Set<String> on) {
        on.add(key);
        BuiltinModules.find(key).requires().forEach(required -> addWithRequired(required, on));
    }

    private static TradePreset trade(SetupAnswers answers) {
        TradePreset trade = TradePresets.find(answers.trade());
        if (trade == null) throw new ApiException(HttpStatus.BAD_REQUEST, "SETUP_TRADE_UNKNOWN");
        return trade;
    }

    private static String regime(SetupAnswers answers, Workspace workspace) {
        return answers.company() != null && answers.company().fiscalRegime() != null
                ? answers.company().fiscalRegime() : workspace.getFiscalRegime();
    }

    private boolean invoicesNotManaged(TradePreset trade, String regime) {
        return (trade.professional() || FLAT_RATE.equals(regime)) && !isReady("professional_invoices");
    }

    private void save(SetupAnswers.Company company) {
        UpdateWorkspaceDto dto = new UpdateWorkspaceDto();
        dto.setName(company.name().trim());
        if (company.vatNumber() != null) {
            String vat = company.vatNumber().isBlank() ? "" : ItalianVat.normalize(company.vatNumber());
            if (vat == null) throw new ApiException(HttpStatus.BAD_REQUEST, "SETUP_VAT_INVALID");
            dto.setVatNumber(vat);
        }
        dto.setCity(company.city());
        dto.setFiscalRegime(company.fiscalRegime());
        workspaceService.update(dto);
    }

    private List<ObjectType> named(TradePreset trade) {
        return trade.names().keySet().stream().sorted().flatMap(key -> objectTypes.findByKey(key).stream()).toList();
    }

    // di serie: quello del programma o quello di un qualsiasi mestiere, in una delle due lingue
    private static boolean isSeriesName(String key, SetupProposal.Names before, ObjectSpec spec) {
        if (spec != null && before.one().equals(spec.label()) && before.many().equals(spec.plural())) return true;
        return TradePresets.ALL.stream()
                .map(trade -> trade.names().get(key))
                .filter(byLanguage -> byLanguage != null)
                .flatMap(byLanguage -> byLanguage.values().stream())
                .anyMatch(name -> before.one().equals(name.get("one")) && before.many().equals(name.get("many")));
    }

    // i tipi del mestiere che l'utente ha spuntato; senza elenco, tutti
    private List<ObjectType> chosenTypes(SetupAnswers answers, TradePreset trade) {
        List<ObjectType> types = named(trade);
        if (answers.renameTypes() == null) return types;
        Set<String> known = types.stream().map(ObjectType::getKey).collect(Collectors.toSet());
        Set<String> wanted = new HashSet<>();
        for (String key : answers.renameTypes()) {
            if (key == null || !known.contains(key)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "SETUP_TYPE_UNKNOWN", Map.of("key", String.valueOf(key)));
            }
            wanted.add(key);
        }
        return types.stream().filter(t -> wanted.contains(t.getKey())).toList();
    }

    private static void rename(ObjectType type, Map<String, Map<String, String>> names) {
        type.setLabels(names);
        type.setLabel(names.get(RequestLanguage.DEFAULT).get("one"));
        type.setPluralLabel(names.get(RequestLanguage.DEFAULT).get("many"));
    }

    private ObjectType invoiceType() {
        return objectTypes.findByKey("invoice").orElseThrow();
    }

    private boolean isReady(String key) {
        return ready.stream().anyMatch(r -> r.key().equals(key));
    }

    private static ApiException noWorkspace() {
        return new ApiException(HttpStatus.NOT_FOUND, "SETUP_NO_COMPANY");
    }
}
