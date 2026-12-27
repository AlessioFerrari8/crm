package app.crm.services;

import app.crm.entities.ObjectType;
import app.crm.entities.PermScope;
import app.crm.exceptions.BadRequestException;
import app.crm.repositories.ObjectTypeRepository;
import app.crm.repositories.RecordRepository;
import app.crm.security.Actor;
import app.crm.security.ActorType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import jakarta.persistence.QueryTimeoutException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DuplicateFinderServiceTest {

    @Mock private RecordRepository records;
    @Mock private RecordQueryService queries;
    @Mock private ObjectTypeRepository types;
    @Mock private RecordAccessService recordAccess;
    @InjectMocks private DuplicateFinderService service;

    private final Actor actor = new Actor(UUID.randomUUID(), ActorType.USER, "anna@example.test", List.of());
    private final ObjectType contact = new ObjectType();

    @BeforeEach
    void setUp() {
        contact.setId(UUID.randomUUID());
        when(recordAccess.authorize(any(), eq("contact"), any())).thenReturn(PermScope.ALL);
        when(recordAccess.scopeFilter(any(), any(), any())).thenReturn(ScopeFilter.ALL);
        when(types.findByKey("contact")).thenReturn(Optional.of(contact));
    }

    // con soglia 0 ogni coppia di record è un "duplicato": 10.000 contatti sono 50 milioni di righe da ordinare
    @Test
    void la_soglia_non_scende_sotto_quella_dell_interfaccia() {
        service.find(actor, "contact", 0);

        verify(queries).duplicates(contact.getId(), 0.3, ScopeFilter.ALL);
    }

    @Test
    void una_ricerca_troppo_lunga_si_ferma_e_lo_dice() {
        when(queries.duplicates(any(), anyDouble(), any())).thenThrow(new QueryTimeoutException("canceling statement"));

        assertThatThrownBy(() -> service.find(actor, "contact", 0.6)).isInstanceOf(BadRequestException.class);
    }
}
