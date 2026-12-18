package net.booksnap.domain.dashboard.api.dto;

import java.util.List;

public record BookStatisticsResponse(List<MostBorrowedBook> mostBorrowed) {
}
