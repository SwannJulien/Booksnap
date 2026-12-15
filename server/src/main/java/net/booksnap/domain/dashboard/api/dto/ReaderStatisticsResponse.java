package net.booksnap.domain.dashboard.api.dto;

import java.util.List;

public record ReaderStatisticsResponse(List<TopReader> topReaders,
                                       List<HouseStatistics> houses,
                                       List<KeyStageStatistics> keyStages) {
}
