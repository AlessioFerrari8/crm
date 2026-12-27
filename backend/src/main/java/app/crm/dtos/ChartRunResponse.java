package app.crm.dtos;

import java.util.List;

public record ChartRunResponse(ChartSummary chart, List<ChartDataPoint> data) {
}
