package net.booksnap.domain.borrowing.api.dto;

import java.util.List;

/**
 * @param holdsToCancel the pending holds that marking the loan as lost would cancel, in queue order
 */
public record LostPreviewResponse(String libraryName, List<HoldToCancel> holdsToCancel) {

    public record HoldToCancel(Long holdId, Long userId, String firstName, String lastName) {}
}
