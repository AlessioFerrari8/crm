package app.crm.config;

import app.crm.AbstractIntegrationTest;
import app.crm.entities.FieldDef;
import app.crm.entities.FieldType;
import app.crm.entities.ObjectType;
import app.crm.repositories.FieldDefRepository;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.PageRepository;
import app.crm.repositories.WorkflowRepository;
import app.crm.services.PageGeneratorService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Transactional
class ObjectTypeSeederTest extends AbstractIntegrationTest {

    // quello che farà un modulo: un tipo suo e un campo su un tipo che c'è già
    private static final SeedContribution BOATS = new SeedContribution() {
        @Override
        public List<ObjectSpec> types() {
            return List.of(new ObjectSpec("boat", "Barca", "Barche", "ship", "#000000",
                    List.of(FieldSpec.of("name", "Nome", FieldType.TEXT).asRequired().inList())).menu("stock", "boats"));
        }

        @Override
        public Map<String, List<FieldSpec>> fields() {
            return Map.of("contact", List.of(FieldSpec.relation("boat", "Barca", "boat")));
        }
    };

    @Autowired private ObjectTypeSeeder seeder;
    @Autowired private ObjectTypeRepository types;
    @Autowired private FieldDefRepository fields;
    @Autowired private PageRepository pages;
    @Autowired private PageGeneratorService generator;
    @Autowired private WorkflowRepository workflows;
    @Autowired private WorkflowSeeder workflowSeeder;
    @Autowired private SeedLedger ledger;
    @Autowired private EntityManager entityManager;

    private ObjectTypeSeeder with(SeedContribution... contributions) {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        for (int i = 0; i < contributions.length; i++) beans.addBean("c" + i, contributions[i]);
        return new ObjectTypeSeeder(types, fields, generator, ledger, beans.getBeanProvider(SeedContribution.class));
    }

    private void run(ObjectTypeSeeder s) {
        entityManager.flush();
        entityManager.clear();
        s.run(null);
        entityManager.flush();
        entityManager.clear();
    }

    private Optional<FieldDef> field(String type, String key) {
        return fields.findByObjectType_IdAndKey(types.findByKey(type).orElseThrow().getId(), key);
    }

    @Test
    void aContributionAddsTypesAndFieldsOnce() {
        run(with(BOATS));
        assertEquals("boats", types.findByKey("boat").orElseThrow().getModuleKey());
        assertTrue(pages.findByKey("boat:list").isPresent());

        fields.delete(field("contact", "boat").orElseThrow());
        run(with(BOATS));
        assertTrue(field("contact", "boat").isEmpty());
    }

    @Test
    void aNewOptionGoesLastOnceAndKeepsTheUsersLabels() {
        FieldDef status = field("quote", "status").orElseThrow();
        List<Map<String, Object>> mine = new ArrayList<>(status.getOptions());
        mine.set(0, Map.of("value", "draft", "label", "Da finire"));
        status.setOptions(mine);
        ObjectTypeSeeder withOption = with(new SeedContribution() {
            @Override
            public Map<String, List<Map<String, Object>>> options() {
                return Map.of("quote.status", List.of(Map.of("value", "test_option", "label", "Prova"),
                        Map.of("value", "draft", "label", "Bozza")));
            }
        });

        run(withOption);
        List<Map<String, Object>> now = field("quote", "status").orElseThrow().getOptions();
        assertEquals(mine.size() + 1, now.size());
        assertEquals("Da finire", now.get(0).get("label"));
        assertEquals("test_option", now.get(now.size() - 1).get("value"));

        // tolta dall'utente: non torna
        field("quote", "status").orElseThrow().setOptions(mine);
        run(withOption);
        assertEquals(mine.size(), field("quote", "status").orElseThrow().getOptions().size());
    }

    @Test
    void everyStatusAndTheContactTypeHaveAStartingValue() {
        assertTrue(seeder.specs().stream().flatMap(s -> s.fields().stream()).filter(f -> f.type() == FieldType.STATUS)
                .allMatch(f -> f.defaultValue() != null));
        assertEquals("private", field("contact", "type").orElseThrow().getDefaultValue());
    }

    @Test
    void seededNamesAreInItalian() {
        assertEquals("Promemoria", types.findByKey("reminder").orElseThrow().getPluralLabel());
        assertEquals("Modello di progetto", types.findByKey("project_template").orElseThrow().getLabel());
        assertEquals("Modelli di progetto", types.findByKey("project_template").orElseThrow().getPluralLabel());
        assertEquals("Ore lavorate", types.findByKey("time_entry").orElseThrow().getLabel());
        assertEquals("Ore lavorate", types.findByKey("time_entry").orElseThrow().getPluralLabel());
    }

    @Test
    void contributionsThatClashStopTheStartup() {
        assertThrows(IllegalStateException.class, () -> with(BOATS, BOATS).specs());
        assertThrows(IllegalStateException.class, () -> with(new SeedContribution() {
            @Override
            public Map<String, List<FieldSpec>> fields() {
                return Map.of("submarine", List.of(FieldSpec.of("depth", "Profondità", FieldType.INTEGER)));
            }
        }).specs());
    }

    @Test
    void aNameChangedByTheUserIsKeptAndAnUntouchedOneFollows() {
        ObjectType lead = types.findByKey("lead").orElseThrow();
        lead.setLabel("Potenziale");
        ObjectType task = types.findByKey("task").orElseThrow();
        String label = task.getLabel();
        // come se l'avesse scritto una versione precedente del programma
        task.setLabel("Vecchio nome");
        task.setSeedHash(ObjectSpec.seedHash("Vecchio nome", task.getPluralLabel(), task.getIcon(), task.getColor()));

        run(seeder);

        assertEquals("Potenziale", types.findByKey("lead").orElseThrow().getLabel());
        assertEquals(label, types.findByKey("task").orElseThrow().getLabel());
    }

    @Test
    void everyDocumentAndActivityHasItsCustomer() {
        Set<String> without = seeder.specs().stream().filter(s -> s.capabilities().contains("party"))
                .filter(s -> s.fields().stream().noneMatch(f -> f.key().equals("company")))
                .map(ObjectSpec::key).collect(Collectors.toSet());

        assertEquals(Set.of(), without);
    }

    @Test
    void onANewDatabaseOnlyInternalWorkflowsAreOn() {
        Set<String> on = workflows.findAll().stream().filter(w -> w.isActive())
                .map(w -> w.getSeedKey()).collect(Collectors.toSet());

        assertTrue(on.contains("ticket-urgent"));
        assertFalse(on.contains("contact-welcome"));
        assertFalse(on.contains("opportunity-won"));
        assertFalse(on.contains("quote-accepted"));
        assertTrue(on.contains("contract-expiring"));
        assertTrue(on.contains("subscription-renewal"));
    }

    @Test
    void aDeletedWorkflowDoesNotComeBack() {
        long before = workflows.count();
        workflows.delete(workflows.findAll().get(0));
        workflows.flush();

        workflowSeeder.run(null);

        assertEquals(before - 1, workflows.count());
    }
}
