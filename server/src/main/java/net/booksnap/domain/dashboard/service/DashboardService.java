package net.booksnap.domain.dashboard.service;

import net.booksnap.domain.dashboard.StatisticsPeriod;
import net.booksnap.domain.dashboard.api.dto.BookStatisticsResponse;
import net.booksnap.domain.dashboard.api.dto.DashboardCountersResponse;
import net.booksnap.domain.dashboard.api.dto.OverdueLoansResponse;
import net.booksnap.domain.dashboard.api.dto.ReaderStatisticsResponse;

public interface DashboardService {
    DashboardCountersResponse getCounters(Long libraryId);

    OverdueLoansResponse getOverdueLoans(Long libraryId);

    BookStatisticsResponse getBookStatistics(StatisticsPeriod period, Long libraryId);

    ReaderStatisticsResponse getReaderStatistics(StatisticsPeriod period, Long libraryId);
}
