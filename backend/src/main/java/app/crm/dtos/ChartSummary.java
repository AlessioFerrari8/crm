package app.crm.dtos;

import app.crm.entities.ChartType;

import java.util.UUID;

public record ChartSummary(UUID id, String label, ChartType type) {
}
