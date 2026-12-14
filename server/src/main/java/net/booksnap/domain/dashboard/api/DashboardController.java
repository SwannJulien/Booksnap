package net.booksnap.domain.dashboard.api;

import net.booksnap.domain.dashboard.StatisticsPeriod;
import net.booksnap.domain.dashboard.api.dto.BookStatisticsResponse;
import net.booksnap.domain.dashboard.api.dto.DashboardCountersResponse;
import net.booksnap.domain.dashboard.api.dto.OverdueLoansResponse;
import net.booksnap.domain.dashboard.api.dto.ReaderStatisticsResponse;
import net.booksnap.domain.dashboard.service.DashboardService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("api/v1/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/counters")
    public DashboardCountersResponse getCounters(@RequestParam(required = false) Long libraryId) {
        return dashboardService.getCounters(libraryId);
    }

    @GetMapping("/overdue-loans")
    public OverdueLoansResponse getOverdueLoans(@RequestParam(required = false) Long libraryId) {
        return dashboardService.getOverdueLoans(libraryId);
    }

    @GetMapping("/book-statistics")
    public BookStatisticsResponse getBookStatistics(
            @RequestParam(defaultValue = "month") StatisticsPeriod period,
            @RequestParam(required = false) Long libraryId) {
        return dashboardService.getBookStatistics(period, libraryId);
    }

    @GetMapping("/reader-statistics")
    public ReaderStatisticsResponse getReaderStatistics(
            @RequestParam(defaultValue = "month") StatisticsPeriod period,
            @RequestParam(required = false) Long libraryId) {
        return dashboardService.getReaderStatistics(period, libraryId);
    }
}
