package it.northleap.backend.services;

import it.northleap.backend.entities.AppModule;
import it.northleap.backend.repositories.AppModuleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ModuleService {

    private final AppModuleRepository appModuleRepository;

    public boolean isEnabled(String key) {
        return appModuleRepository.findById(key).map(AppModule::isEnabled).orElse(true);
    }

    public List<String> disabledKeys() {
        return appModuleRepository.findByEnabledFalseOrderByKeyAsc().stream().map(AppModule::getKey).toList();
    }
}
