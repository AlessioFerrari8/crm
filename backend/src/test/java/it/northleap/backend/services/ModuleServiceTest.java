package it.northleap.backend.services;

import it.northleap.backend.entities.AppModule;
import it.northleap.backend.repositories.AppModuleRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ModuleServiceTest {

    @Test
    void aModuleIsOnUntilSomeoneSwitchesItOff() {
        AppModuleRepository repository = mock(AppModuleRepository.class);
        AppModule off = new AppModule();
        off.setEnabled(false);
        when(repository.findById("stock")).thenReturn(Optional.of(off));
        when(repository.findById("quotes")).thenReturn(Optional.empty());

        ModuleService service = new ModuleService(repository);

        assertFalse(service.isEnabled("stock"));
        assertTrue(service.isEnabled("quotes"));
    }
}
