package dev.canverse.stocks.investment.dashboard;

import dev.canverse.stocks.investment.trade.RealizedProfitSeries;
import dev.canverse.stocks.investment.valuation.HistoricalValuationSeries;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/dashboards")
public class DashboardController {
    private final DashboardService dashboardService;

    @GetMapping
    public List<DashboardSummary> listDashboards() {
        return dashboardService.listDashboards();
    }

    @GetMapping("/{dashboardId}")
    public DashboardView getDashboard(@PathVariable String dashboardId) {
        return dashboardService.getDashboard(Long.parseLong(dashboardId));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public void createDashboard(@Valid @RequestBody CreateDashboardRequest request) {
        dashboardService.create(request);
    }

    @GetMapping("/{dashboardId}/realized-profit")
    public RealizedProfitSeries realizedDashboardProfit(@PathVariable String dashboardId, @RequestParam String currency,
        @RequestParam(defaultValue = "SIX_MONTHS") RealizedProfitSeries.Range range,
        @RequestParam(defaultValue = "MONTH") RealizedProfitSeries.Grouping grouping) {
        return dashboardService.realizedSeries(Long.parseLong(dashboardId), currency, range, grouping);
    }

    @GetMapping("/{dashboardId}/historical-valuation")
    public HistoricalValuationSeries historicalDashboardValuation(@PathVariable String dashboardId, @RequestParam LocalDate from,
        @RequestParam LocalDate to, @RequestParam(required = false) String currency) {
        return dashboardService.historicalValuation(Long.parseLong(dashboardId), from, to, currency);
    }

    @DeleteMapping("/{dashboardId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteDashboard(@PathVariable String dashboardId) {
        dashboardService.delete(Long.parseLong(dashboardId));
    }
}
