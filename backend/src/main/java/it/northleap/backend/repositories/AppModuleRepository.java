package it.northleap.backend.repositories;

import it.northleap.backend.entities.AppModule;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppModuleRepository extends JpaRepository<AppModule, String> {
}
