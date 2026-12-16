package net.booksnap.domain.demo.api.dto;

import java.util.List;

public record DemoModeResponse(boolean enabled, List<DemoAccountResponse> accounts) {
}
