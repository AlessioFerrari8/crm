package app.crm.services;

import java.util.UUID;

// title, status e ownerId a null non cambiano quello che c'è; alla creazione il titolo si ricava dai dati e il proprietario è
// chi scrive. workflows: se le automazioni devono partire. chain: le automazioni che hanno portato a questa scrittura
public record WriteOptions(String title, String status, UUID ownerId, String ip, WriteOrigin origin, boolean workflows,
                           WorkflowChain chain) {

    public WriteOptions(String title, String status, UUID ownerId, String ip, WriteOrigin origin, boolean workflows) {
        this(title, status, ownerId, ip, origin, workflows, WorkflowChain.from(origin));
    }

    public static WriteOptions of(WriteOrigin origin, String ip) {
        return new WriteOptions(null, null, null, ip, origin, true);
    }
}
