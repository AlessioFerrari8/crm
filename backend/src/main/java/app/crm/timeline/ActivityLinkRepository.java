package app.crm.timeline;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ActivityLinkRepository extends JpaRepository<ActivityLink, UUID> {

    List<ActivityLink> findByActivityId(UUID activityId);

    // un collegamento che c'è già resta com'è
    @Modifying
    @Query(value = """
            insert into activity_link (id, activity_id, record_id, role)
            select gen_random_uuid(), l.activity_id, :to, 'participant'
            from activity_link l where l.record_id = :from
            on conflict (activity_id, record_id) do nothing
            """, nativeQuery = true)
    void copy(@Param("from") UUID from, @Param("to") UUID to);
}
