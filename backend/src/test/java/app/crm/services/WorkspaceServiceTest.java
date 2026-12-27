package app.crm.services;

import app.crm.dtos.UpdateWorkspaceDto;
import app.crm.dtos.WorkspaceBrandResponse;
import app.crm.dtos.WorkspaceProfileResponse;
import app.crm.entities.Workspace;
import app.crm.exceptions.NotFoundException;
import app.crm.repositories.WorkspaceRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkspaceServiceTest {

    @Mock
    private WorkspaceRepository workspaceRepository;

    private WorkspaceService newService() {
        return new WorkspaceService(workspaceRepository);
    }

    private Workspace existingWorkspace() {
        Workspace ws = new Workspace();
        ws.setName("Officina Rossi");
        ws.setBrandColor("#0A84FF");
        return ws;
    }

    @Test
    void getMapsTheCurrentWorkspace() {
        when(workspaceRepository.findTopByOrderByCreatedAtAsc()).thenReturn(Optional.of(existingWorkspace()));

        WorkspaceBrandResponse result = newService().get();

        assertEquals("Officina Rossi", result.name());
        assertEquals("#0A84FF", result.brandColor());
    }

    @Test
    void getProfileReturnsTheCurrentWorkspace() {
        when(workspaceRepository.findTopByOrderByCreatedAtAsc()).thenReturn(Optional.of(existingWorkspace()));

        WorkspaceProfileResponse result = newService().getProfile();

        assertEquals("Officina Rossi", result.name());
        assertEquals("#0A84FF", result.brandColor());
    }

    // regressione: update() scriveva 5 volte setLegalName, e P.IVA, CF, indirizzo e contatti non venivano mai
    // salvati, questo comportava che l'intestazione del PDF usciva vuota
    @Test
    void updateSavesEveryFiscalField() {
        Workspace ws = existingWorkspace();
        when(workspaceRepository.findTopByOrderByCreatedAtAsc()).thenReturn(Optional.of(ws));
        UpdateWorkspaceDto dto = new UpdateWorkspaceDto();
        dto.setName("Officina Rossi");
        dto.setLegalName("Officina Rossi S.r.l.");
        dto.setVatNumber("IT01234567890");
        dto.setTaxCode("01234567890");
        dto.setAddress("Via Esempio 10");
        dto.setContactLine("info@example.test");
        dto.setProvince("tn");

        newService().update(dto);

        assertEquals("Officina Rossi S.r.l.", ws.getLegalName());
        assertEquals("IT01234567890", ws.getVatNumber());
        assertEquals("01234567890", ws.getTaxCode());
        assertEquals("Via Esempio 10", ws.getAddress());
        assertEquals("info@example.test", ws.getContactLine());
        assertEquals("TN", ws.getProvince());
    }

    @Test
    void updateRenamesAndPersists() {
        Workspace ws = existingWorkspace();
        when(workspaceRepository.findTopByOrderByCreatedAtAsc()).thenReturn(Optional.of(ws));

        UpdateWorkspaceDto dto = new UpdateWorkspaceDto();
        dto.setName("Acme Inc.");
        WorkspaceBrandResponse result = newService().update(dto);

        assertEquals("Acme Inc.", ws.getName());
        assertEquals("Acme Inc.", result.name());
        // brandColor non fornito -> resta invariato
        assertEquals("#0A84FF", ws.getBrandColor());
        verify(workspaceRepository).save(ws);
    }

    @Test
    void updateOnlyTouchesBrandFieldsWhenProvided() {
        Workspace ws = existingWorkspace();
        when(workspaceRepository.findTopByOrderByCreatedAtAsc()).thenReturn(Optional.of(ws));

        UpdateWorkspaceDto dto = new UpdateWorkspaceDto();
        dto.setName("Acme Inc.");
        dto.setBrandColor("#FF0000");
        dto.setLogoUrl("https://example.com/logo.png");
        newService().update(dto);

        assertEquals("#FF0000", ws.getBrandColor());
        assertEquals("https://example.com/logo.png", ws.getLogoUrl());
    }

    @Test
    void throwsWhenNoWorkspaceConfigured() {
        when(workspaceRepository.findTopByOrderByCreatedAtAsc()).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> newService().get());
    }
}
