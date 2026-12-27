package it.northleap.backend.services;

import it.northleap.backend.entities.AppModule;
import it.northleap.backend.repositories.AppModuleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ModuleService {

    private final AppModuleRepository appModuleRepository;

    public boolean isEnabled(String key) {
        return appModuleRepository.findById(key).map(AppModule::isEnabled).orElse(true);
    }
}
