package app.crm.services;

import app.crm.dtos.AuditLogView;
import app.crm.entities.AuditLog;
import app.crm.entities.FieldDef;
import app.crm.entities.ObjectType;
import app.crm.repositories.AuditLogRepository;
import app.crm.repositories.ObjectTypeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuditQueryServiceTest {

    @Mock
    private AuditLogRepository auditLogRepository;
    @Mock
    private ObjectTypeRepository objectTypeRepository;

    private AuditQueryService service;

    @BeforeEach
    void setUp() {
        service = new AuditQueryService(auditLogRepository, objectTypeRepository);
    }

    @Test
    void usesBothFiltersWhenResourceAndResourceIdProvided() {
        when(auditLogRepository.findTop100ByResourceAndResourceIdOrderByCreatedAtDesc("record", "123"))
                .thenReturn(List.of(new AuditLog()));

        List<AuditLogView> result = service.list("record", "123");

        assertEquals(1, result.size());
        verify(auditLogRepository).findTop100ByResourceAndResourceIdOrderByCreatedAtDesc("record", "123");
        verifyNoMoreInteractions(auditLogRepository);
    }

    @Test
    void usesResourceOnlyFilter() {
        when(auditLogRepository.findTop100ByResourceOrderByCreatedAtDesc("record")).thenReturn(List.of());

        service.list("record", null);

        verify(auditLogRepository).findTop100ByResourceOrderByCreatedAtDesc("record");
        verifyNoMoreInteractions(auditLogRepository);
    }

    @Test
    void usesResourceIdOnlyFilter() {
        when(auditLogRepository.findTop100ByResourceIdOrderByCreatedAtDesc("123")).thenReturn(List.of());

        service.list(null, "123");

        verify(auditLogRepository).findTop100ByResourceIdOrderByCreatedAtDesc("123");
        verifyNoMoreInteractions(auditLogRepository);
    }

    @Test
    void usesNoFilterWhenBothAbsent() {
        when(auditLogRepository.findTop100ByOrderByCreatedAtDesc()).thenReturn(List.of());

        service.list(null, null);

        verify(auditLogRepository).findTop100ByOrderByCreatedAtDesc();
        verifyNoMoreInteractions(auditLogRepository);
    }

    // acceptToken qui è stato reso visibile dalle impostazioni
    @Test
    void leavesHiddenFieldsOutWithoutTouchingTheSavedRow() {
        ObjectType quote = new ObjectType();
        quote.getFields().addAll(List.of(field("total", false), field("previousVersion", true), field("acceptToken", false)));
        when(objectTypeRepository.findByKey("quote")).thenReturn(Optional.of(quote));
        AuditLog update = log(Map.of("before", Map.of("total", 900, "previousVersion", "1"), "after", Map.of("total", 1100, "acceptToken", "segreto")));
        AuditLog bulk = log(Map.of("ids", List.of("a"), "set", Map.of("total", 5, "acceptToken", "segreto")));
        when(auditLogRepository.findTop100ByResourceOrderByCreatedAtDesc("quote")).thenReturn(List.of(update, bulk, log(null)));

        List<Map<String, Object>> shown = service.list("quote", null).stream().map(AuditLogView::diff).toList();

        assertEquals(Map.of("before", Map.of("total", 900), "after", Map.of("total", 1100)), shown.get(0));
        assertEquals(Map.of("ids", List.of("a"), "set", Map.of("total", 5)), shown.get(1));
        assertNull(shown.get(2));
        assertEquals(Map.of("total", 1100, "acceptToken", "segreto"), update.getDiff().get("after"));
    }

    private static AuditLog log(Map<String, Object> diff) {
        AuditLog log = new AuditLog();
        log.setResource("quote");
        log.setDiff(diff);
        return log;
    }

    private static FieldDef field(String key, boolean hidden) {
        FieldDef field = new FieldDef();
        field.setKey(key);
        field.setHidden(hidden);
        return field;
    }
}
