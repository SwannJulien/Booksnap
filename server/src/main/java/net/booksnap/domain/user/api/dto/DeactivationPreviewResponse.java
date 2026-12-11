package net.booksnap.domain.user.api.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * @param loansInProgress the loans that refuse the deactivation, earliest due first
 * @param holdsToExpire   the pending and active holds a deactivation would expire
 */
public record DeactivationPreviewResponse(List<LoanInProgress> loansInProgress, long holdsToExpire) {

    public record LoanInProgress(Long borrowingId, String title, String identificationCode,
                                 LocalDate endDate, boolean late) {}
}
