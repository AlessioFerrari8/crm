package app.crm.repositories;

import app.crm.entities.AppModule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AppModuleRepository extends JpaRepository<AppModule, String> {

    List<AppModule> findByEnabledFalseOrderByKeyAsc();
}
