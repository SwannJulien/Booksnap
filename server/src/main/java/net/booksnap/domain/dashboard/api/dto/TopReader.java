package net.booksnap.domain.dashboard.api.dto;

import net.booksnap.domain.book.KeyStage;

public record TopReader(Long userId, String firstName, String lastName,
                        KeyStage keyStage, String house, long loans) {
}
