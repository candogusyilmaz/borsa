package dev.canverse.stocks.investment.dashboard;

import jakarta.validation.Valid;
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
    public DashboardView getDashboard(@PathVariable long dashboardId) {
        return dashboardService.getDashboard(dashboardId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public void createDashboard(@Valid @RequestBody CreateDashboardRequest request) {
        dashboardService.create(request);
    }

    @GetMapping("/{dashboardId}/trades")
    public List<DashboardTrade> listDashboardTrades(@PathVariable long dashboardId) {
        return dashboardService.listTrades(dashboardId);
    }

    @DeleteMapping("/{dashboardId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteDashboard(@PathVariable long dashboardId) {
        dashboardService.delete(dashboardId);
    }
}
