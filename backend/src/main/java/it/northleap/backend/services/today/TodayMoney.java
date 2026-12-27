package it.northleap.backend.services.today;

import java.math.BigDecimal;

public record TodayMoney(BigDecimal toCollect, BigDecimal overdue, long overdueCount, BigDecimal invoicedThisMonth) {
}
