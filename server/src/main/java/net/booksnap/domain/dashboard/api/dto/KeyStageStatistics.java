package net.booksnap.domain.dashboard.api.dto;

import net.booksnap.domain.book.KeyStage;

public record KeyStageStatistics(KeyStage keyStage, long loans, long students) {
}
