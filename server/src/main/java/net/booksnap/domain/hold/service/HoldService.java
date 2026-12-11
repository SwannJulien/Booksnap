package net.booksnap.domain.hold.service;

import net.booksnap.domain.common.dto.PagedResponse;
import net.booksnap.domain.copy.Copy;
import net.booksnap.domain.hold.Hold;
import net.booksnap.domain.hold.Status;
import net.booksnap.domain.hold.api.dto.CreateHoldRequest;
import net.booksnap.domain.hold.api.dto.CreateHoldResponse;
import net.booksnap.domain.hold.api.dto.HoldResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface HoldService {

    CreateHoldResponse createHold(CreateHoldRequest createHoldRequest);

    PagedResponse<HoldResponse> getHolds(String q, Status status, Pageable pageable);

    Long promoteNextPendingHold(Copy copy);

    boolean expireHold(Long holdId);

    int expireAllOf(Long userId);

    List<Hold> findHoldsLeftWithoutCopy(Copy lostCopy);

    List<Long> cancelHoldsLeftWithoutCopy(Copy lostCopy);
}
