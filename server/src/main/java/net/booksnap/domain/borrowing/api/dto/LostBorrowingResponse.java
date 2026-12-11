package net.booksnap.domain.borrowing.api.dto;

import net.booksnap.domain.borrowing.Status;

import java.time.LocalDate;

/**
 * @param copyStatus status of the copy once the trigger has run; 'lost'
 */
public record LostBorrowingResponse(
        Long id,
        Long copyId,
        Long userId,
        Status status,
        LocalDate lostOn,
        net.booksnap.domain.copy.Status copyStatus
) {}
