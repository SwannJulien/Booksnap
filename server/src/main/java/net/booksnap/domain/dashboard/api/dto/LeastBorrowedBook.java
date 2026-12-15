package net.booksnap.domain.dashboard.api.dto;

import java.time.LocalDate;

public record LeastBorrowedBook(Long bookId, String title, long loans, LocalDate lastBorrowed) {
}
