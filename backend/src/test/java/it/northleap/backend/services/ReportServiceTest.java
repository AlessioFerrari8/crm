package it.northleap.backend.services;

import it.northleap.backend.entities.PermScope;
import it.northleap.backend.exceptions.BadRequestException;
import it.northleap.backend.repositories.ReportRepository;
import it.northleap.backend.security.Actor;
import it.northleap.backend.security.ActorType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

    private static final Map<String, Object> COUNT = Map.of("aggregate", "COUNT");
    private static final Map<String, Object> BY_STATUS = Map.of("field", "status");

    @Mock private ReportRepository repository;
    @Mock private ReportEngine engine;
    @Mock private RbacService rbac;
    @Mock private RecordAccessService recordAccess;

    // ogni raggruppamento e ogni metrica è una colonna calcolata su tutti i record del modulo
    private static Stream<Map<String, Object>> oversizedOrBroken() {
        return Stream.of(
                Map.of("objectKey", "deal", "metrics", Collections.nCopies(1000, COUNT)),
                Map.of("objectKey", "deal", "metrics", List.of(COUNT), "rows", Collections.nCopies(500, BY_STATUS)),
                Map.of("objectKey", "deal", "metrics", List.of(COUNT), "rows", Collections.nCopies(6, BY_STATUS), "columns", Collections.nCopies(6, BY_STATUS)),
                Map.of("objectKey", "deal", "metrics", List.of(COUNT), "limit", -1),
                Map.of("objectKey", "deal", "metrics", List.of(Map.of("aggregate", "NON_ESISTE"))));
    }

    @ParameterizedTest
    @MethodSource("oversizedOrBroken")
    void un_report_fuori_misura_e_un_400_e_non_arriva_al_database(Map<String, Object> query) {
        ReportService service = new ReportService(repository, engine, rbac, recordAccess, JsonMapper.builder().build());
        Actor actor = new Actor(UUID.randomUUID(), ActorType.USER, "anna@example.test", List.of());

        assertThatThrownBy(() -> service.preview(actor, query)).isInstanceOf(BadRequestException.class);

        verifyNoInteractions(engine);
    }

    @Test
    void un_report_normale_arriva_al_motore() {
        ReportService service = new ReportService(repository, engine, rbac, recordAccess, JsonMapper.builder().build());
        Actor actor = new Actor(UUID.randomUUID(), ActorType.USER, "anna@example.test", List.of());
        when(recordAccess.authorize(any(), eq("deal"), any())).thenReturn(PermScope.ALL);

        service.preview(actor, Map.of("objectKey", "deal", "metrics", List.of(COUNT), "rows", List.of(BY_STATUS), "limit", 10));

        assertThat(mockingDetails(engine).getInvocations()).hasSize(1);
    }
}
