package net.booksnap.domain.dashboard.service;

import net.booksnap.domain.dashboard.api.dto.DashboardCountersResponse;

public interface DashboardService {
    DashboardCountersResponse getCounters(Long libraryId);
}
