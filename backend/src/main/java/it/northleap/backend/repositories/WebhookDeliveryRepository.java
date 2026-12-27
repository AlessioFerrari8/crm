package it.northleap.backend.repositories;

import it.northleap.backend.entities.WebhookDelivery;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WebhookDeliveryRepository extends JpaRepository<WebhookDelivery, String> {

    // 1 la prima volta, 0 se questa consegna c'è già. Va chiamata nella transazione che la elabora: se quella fallisce
    // anche la riga sparisce, e il nuovo tentativo del mittente passa
    @Modifying
    @Query(value = "insert into webhook_delivery (signature, received_at) values (:signature, now()) on conflict do nothing", nativeQuery = true)
    int remember(@Param("signature") String signature);
}
