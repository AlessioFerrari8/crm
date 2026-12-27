package it.northleap.backend.dtos;

import java.math.BigDecimal;

// month nella forma "2026-12": il nome del mese lo scrive il frontend, nella lingua di chi guarda
public record RevenuePoint(String month, BigDecimal fatturato) {
}
