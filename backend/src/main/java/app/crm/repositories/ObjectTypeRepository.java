package app.crm.repositories;

import app.crm.entities.ObjectType;
import app.crm.modules.TypeSwitch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ObjectTypeRepository extends JpaRepository<ObjectType, UUID> {
    Optional<ObjectType> findByKey(String key);
    List<ObjectType> findAllByOrderBySortOrderAscKeyAsc();

    @Query("select new app.crm.modules.TypeSwitch(t.key, t.moduleKey, t.isEnabled) from ObjectType t order by t.sortOrder")
    List<TypeSwitch> findSwitches();
}
