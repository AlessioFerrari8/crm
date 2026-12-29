package app.crm.timeline;

import java.util.List;
import java.util.UUID;

// un'attività appena salvata, dentro la sua transazione. recordIds: i record di cui parla, il principale per primo
public record ActivityRecorded(Activity activity, List<UUID> recordIds) {
}
