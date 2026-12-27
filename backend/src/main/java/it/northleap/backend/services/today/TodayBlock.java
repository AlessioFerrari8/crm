package it.northleap.backend.services.today;

import java.util.List;

// total conta tutte le righe, items solo quelle mostrate
public record TodayBlock(String key, long total, List<TodayItem> items) {
}
