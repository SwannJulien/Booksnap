package net.booksnap.domain.copy.api.dto;

import jakarta.validation.constraints.Size;
import net.booksnap.domain.copy.Status;

import static net.booksnap.domain.book.api.dto.BookFieldRules.MAX_LENGTH;
import static net.booksnap.domain.book.api.dto.BookFieldRules.SECTION_NAME_TOO_LONG;

public record UpdateCopyRequest(
        Long libraryId,
        @Size(max = MAX_LENGTH, message = SECTION_NAME_TOO_LONG)
        String sectionName,
        Status status
) {}