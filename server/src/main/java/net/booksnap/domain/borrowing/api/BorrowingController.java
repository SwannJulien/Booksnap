package net.booksnap.domain.borrowing.api;

import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import net.booksnap.domain.borrowing.Status;
import net.booksnap.domain.borrowing.api.dto.BorrowingResponse;
import net.booksnap.domain.borrowing.api.dto.CreateBorrowingRequest;
import net.booksnap.domain.borrowing.api.dto.CreateBorrowingResponse;
import net.booksnap.domain.borrowing.api.dto.GetBorrowingResponse;
import net.booksnap.domain.borrowing.api.dto.LostBorrowingResponse;
import net.booksnap.domain.borrowing.api.dto.LostPreviewResponse;
import net.booksnap.domain.borrowing.api.dto.ReturnBorrowingResponse;
import net.booksnap.domain.borrowing.service.BorrowingService;
import net.booksnap.domain.common.dto.PagedResponse;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import static net.booksnap.domain.common.api.QueryParameterRules.SEARCH_TOO_LONG;
import static net.booksnap.domain.common.api.QueryParameterRules.requireAtMostMaxLength;

@Slf4j
@RestController
@Validated
@RequestMapping("api/v1/borrowings")
public class BorrowingController {

    private final BorrowingService borrowingService;

    public BorrowingController(BorrowingService borrowingService) {
        this.borrowingService = borrowingService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreateBorrowingResponse createBorrowing(@RequestBody @Valid CreateBorrowingRequest createBorrowingRequest) {
        return borrowingService.createBorrowing(createBorrowingRequest);
    }

    @PostMapping("/{borrowingId}/return")
    public ReturnBorrowingResponse returnBorrowing(@PathVariable Long borrowingId) {
        return borrowingService.returnBorrowing(borrowingId);
    }

    @PostMapping("/{borrowingId}/lost")
    public LostBorrowingResponse markBorrowingLost(@PathVariable Long borrowingId) {
        return borrowingService.markBorrowingLost(borrowingId);
    }

    @GetMapping("/{borrowingId}/lost-preview")
    public LostPreviewResponse previewBorrowingLost(@PathVariable Long borrowingId) {
        return borrowingService.previewBorrowingLost(borrowingId);
    }

    @GetMapping
    public PagedResponse<BorrowingResponse> getBorrowings(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Status status,
            @PageableDefault(size = 10, sort = "endDate") Pageable pageable) {
        requireAtMostMaxLength(q, SEARCH_TOO_LONG);
        return borrowingService.getActiveBorrowings(q, status, pageable);
    }

    @GetMapping("/{copyId}")
    public GetBorrowingResponse getBorrowingByCopyId(@PathVariable Long copyId) {
        return borrowingService.getActiveBorrowingByCopyId(copyId);
    }
}
