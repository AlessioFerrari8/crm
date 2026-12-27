package app.crm.services;

import app.crm.entities.AppModule;
import app.crm.repositories.AppModuleRepository;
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
