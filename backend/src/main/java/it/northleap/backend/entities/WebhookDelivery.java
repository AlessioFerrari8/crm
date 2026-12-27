package it.northleap.backend.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

// Le consegne già ricevute, riconosciute dalla firma: dipende dal segreto e dal corpo, quindi due firme uguali sono la
// stessa consegna. Si scrive solo da WebhookDeliveryRepository.remember
@Entity
@Table(name = "webhook_delivery")
@Getter
@NoArgsConstructor
public class WebhookDelivery {

    @Id
    @Column(length = 64)
    private String signature;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;
}
