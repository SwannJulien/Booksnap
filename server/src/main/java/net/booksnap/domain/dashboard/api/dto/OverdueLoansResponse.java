package net.booksnap.domain.dashboard.api.dto;

import net.booksnap.domain.book.KeyStage;

import java.time.LocalDate;
import java.util.List;

public record OverdueLoansResponse(long total, List<OverdueLoan> loans) {

    public record OverdueLoan(Long id, LocalDate endDate, String bookTitle,
                              String identificationCode, Borrower borrower) {
    }

    public record Borrower(Long id, String firstName, String lastName,
                           KeyStage keyStage, String house) {
    }
}
