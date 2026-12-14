package net.booksnap.domain.dashboard.api.dto;

public record MostBorrowedBook(Long bookId, String title, long loans) {
}
