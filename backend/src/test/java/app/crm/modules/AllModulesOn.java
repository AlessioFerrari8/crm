package app.crm.modules;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

/** Per i test che costruiscono i servizi a mano: niente è spento. */
public final class AllModulesOn {

    private AllModulesOn() {
    }

    public static ModuleService service() {
        ModuleService service = mock(ModuleService.class);
        lenient().when(service.isEnabled(any())).thenReturn(true);
        lenient().when(service.isTypeEnabled(any())).thenReturn(true);
        return service;
    }
}
