package net.booksnap.domain.dashboard.service;

import net.booksnap.domain.dashboard.api.dto.DashboardCountersResponse;
import net.booksnap.domain.dashboard.api.dto.OverdueLoansResponse;

public interface DashboardService {
    DashboardCountersResponse getCounters(Long libraryId);

    OverdueLoansResponse getOverdueLoans(Long libraryId);
}
