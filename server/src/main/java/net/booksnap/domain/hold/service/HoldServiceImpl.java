package net.booksnap.domain.hold.service;

import jakarta.persistence.EntityManager;
import lombok.extern.slf4j.Slf4j;
import net.booksnap.domain.author.Author;
import net.booksnap.domain.book.Book;
import net.booksnap.domain.common.dto.PagedResponse;
import net.booksnap.domain.copy.Copy;
import net.booksnap.domain.copy.repository.CopyRepository;
import net.booksnap.domain.hold.Hold;
import net.booksnap.domain.hold.Status;
import net.booksnap.domain.hold.api.dto.CreateHoldRequest;
import net.booksnap.domain.hold.api.dto.CreateHoldResponse;
import net.booksnap.domain.hold.api.dto.HoldResponse;
import net.booksnap.domain.hold.repository.HoldRepository;
import net.booksnap.domain.library.Library;
import net.booksnap.domain.user.User;
import net.booksnap.domain.user.repository.UserRepository;
import net.booksnap.exception.copy.CopyNotFoundException;
import net.booksnap.exception.hold.BookHasAvailableCopyException;
import net.booksnap.exception.hold.HoldAlreadyExistsException;
import net.booksnap.exception.hold.NoCopyLeftException;
import net.booksnap.exception.user.AccountDeactivatedException;
import net.booksnap.exception.user.UserNotFoundException;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
public class HoldServiceImpl implements HoldService {

    private final HoldRepository holdRepository;
    private final CopyRepository copyRepository;
    private final UserRepository userRepository;
    private final EntityManager entityManager;

    public HoldServiceImpl(HoldRepository holdRepository,
                           CopyRepository copyRepository,
                           UserRepository userRepository,
                           EntityManager entityManager) {
        this.holdRepository = holdRepository;
        this.copyRepository = copyRepository;
        this.userRepository = userRepository;
        this.entityManager = entityManager;
    }

    /**
     * Queues a student for the book of the given copy, at that copy's library. A hold is only
     * allowed once every copy of the book at that library is out: if one is available it must
     * be borrowed instead. The hold is created 'pending' with no copy attached — a copy is
     * only assigned later, when one is returned and this hold reaches the head of the queue
     * (see #promoteNextPendingHold).
     */
    @Transactional
    public CreateHoldResponse createHold(CreateHoldRequest createHoldRequest) {
        Copy copy = copyRepository.findByIdAndDeletedAtIsNull(createHoldRequest.copyId())
                .orElseThrow(() -> new CopyNotFoundException(createHoldRequest.copyId()));

        User user = userRepository.findByIdForShare(createHoldRequest.userId())
                .orElseThrow(() -> new UserNotFoundException(createHoldRequest.userId()));
        if (user.isDeactivated()) {
            throw new AccountDeactivatedException();
        }

        Book book = copy.getBook();
        Library library = copy.getLibrary();

        // An available copy is meant to be borrowed, not reserved (a pending hold would never
        // get promoted otherwise). Counted in the database: the entity's status can be stale.
        if (copyRepository.countByBookIdAndLibraryIdAndStatusAndDeletedAtIsNull(
                book.getId(), library.getId(), net.booksnap.domain.copy.Status.available) > 0) {
            throw new BookHasAvailableCopyException(library.getName());
        }

        if (copy.getStatus() == net.booksnap.domain.copy.Status.lost && !hasCopyLeftBesides(copy)) {
            throw new NoCopyLeftException(library.getName());
        }

        // A student may only queue once per book (also guarded by a unique DB index)
        if (holdRepository.existsByUserIdAndBookIdAndStatusIn(
                user.getId(), book.getId(), List.of(Status.pending, Status.active))) {
            throw new HoldAlreadyExistsException(user.getId(), book.getId());
        }

        Hold hold = new Hold();
        hold.setBook(book);
        hold.setLibrary(library);
        hold.setUser(user);
        hold.setStatus(Status.pending);

        Hold savedHold = holdRepository.save(hold);

        long queuePosition = holdRepository.countByBookIdAndLibraryIdAndStatus(
                book.getId(), library.getId(), Status.pending);

        log.info("Hold {} created for user {} on book {} (queue position {})",
                savedHold.getId(), user.getId(), book.getId(), queuePosition);

        return new CreateHoldResponse(
                savedHold.getId(),
                book.getId(),
                user.getId(),
                savedHold.getStatus(),
                savedHold.getStartDate(),
                savedHold.getEndDate(),
                queuePosition
        );
    }

    /**
     * Lists the holds that are still going somewhere. Fulfilled holds became loans,
     * expired ones lapsed and cancelled ones were withdrawn, so like the loans list, they
     * are left out unless asked for by status.
     */
    @Transactional(readOnly = true)
    public PagedResponse<HoldResponse> getHolds(String q, Status status, Pageable pageable) {
        List<Status> statuses = status != null
                ? List.of(status)
                : List.of(Status.pending, Status.active);
        String query = q == null ? "" : q.trim();

        return PagedResponse.of(holdRepository
                .findByStatusInAndUserMatching(statuses, query, pageable)
                .map(HoldServiceImpl::toHoldResponse));
    }

    /**
     * Assigns a freed copy to the student who has been queued longest for that book at the
     * copy's library.
     * Does nothing if the copy is not available — a damaged copy stays damaged, and a
     * copy already on hold is spoken for. The caller flushes its own write to the copy
     * first, so the hold's trigger fires after it.
     * Lives here rather than in a trigger because a promotion also has to notify the student.
     *
     * @return the id of the promoted hold, or null if nobody was queued
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Long promoteNextPendingHold(Copy copy) {
        if (copy.getStatus() != net.booksnap.domain.copy.Status.available) {
            return null;
        }

        return holdRepository
                .findFirstByBookIdAndLibraryIdAndStatusOrderByCreatedDateAsc(
                        copy.getBook().getId(), copy.getLibrary().getId(), Status.pending)
                .map(hold -> {
                    LocalDate today = LocalDate.now();
                    hold.setCopy(copy);
                    hold.setStatus(Status.active);
                    hold.setStartDate(today);
                    hold.setEndDate(today.plusDays(copy.getLibrary().getPickupWindowDays()));
                    holdRepository.saveAndFlush(hold);
                    entityManager.refresh(copy);

                    // TODO: notify the user (hold_ready) once NotificationService exists
                    log.info("Hold {} promoted to active on copy {}, to collect by {}",
                            hold.getId(), copy.getId(), hold.getEndDate());
                    return hold.getId();
                })
                .orElse(null);
    }

    /**
     * Expires an active hold nobody collected and offers its copy to the next student in
     * line. The expiry is flushed first: the trigger frees the copy, and only a freshly
     * read 'available' copy can be promoted onto.
     *
     * @return false if the hold is gone or no longer active
     */
    @Transactional
    public boolean expireHold(Long holdId) {
        Hold hold = holdRepository.findById(holdId)
                .filter(h -> h.getStatus() == Status.active)
                .orElse(null);
        if (hold == null) {
            return false;
        }

        hold.setStatus(Status.expired);
        holdRepository.saveAndFlush(hold);

        Copy copy = hold.getCopy();
        entityManager.refresh(copy);
        promoteNextPendingHold(copy);
        return true;
    }

    /**
     * Expires every pending and active hold of an account that is being deactivated. Runs inside
     * the deactivation's transaction: no hold may lapse for a deactivation that rolls back.
     * Pending holds go first, in one flush, since they hold no copy. Each active one then goes
     * through #expireHold, so its copy is freed and promoted before the next is touched.
     *
     * @return how many holds expired
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int expireAllOf(Long userId) {
        List<Hold> holds = holdRepository.findByUserIdAndStatusInOrderByCreatedDateAsc(
                userId, List.of(Status.pending, Status.active));
        // Re-read once locked: a hold promoted by a concurrent return must be expired as the
        // active hold it now is. Saving it as a stale 'pending' would clear its copy_id and
        // leave the copy on hold for nobody.
        holds.forEach(entityManager::refresh);

        List<Hold> pending = holds.stream().filter(hold -> hold.getStatus() == Status.pending).toList();
        pending.forEach(hold -> hold.setStatus(Status.expired));
        holdRepository.saveAllAndFlush(pending);

        long expiredActive = holds.stream()
                .filter(hold -> hold.getStatus() == Status.active)
                .filter(hold -> expireHold(hold.getId()))
                .count();

        int expired = pending.size() + (int) expiredActive;
        log.info("{} holds of user {} expired on deactivation", expired, userId);
        return expired;
    }

    @Transactional(readOnly = true)
    public List<Hold> findHoldsLeftWithoutCopy(Copy lostCopy) {
        if (hasCopyLeftBesides(lostCopy)) {
            return List.of();
        }
        return holdRepository.findByBookIdAndLibraryIdAndStatusOrderByCreatedDateAsc(
                lostCopy.getBook().getId(), lostCopy.getLibrary().getId(), Status.pending);
    }

    /**
     * Cancels the pending queue of a library that has just lost its last copy of a book.
     * Runs inside the loss's transaction: the cancellation must not outlive a loss that
     * rolls back.
     *
     * @return the ids of the cancelled holds
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Long> cancelHoldsLeftWithoutCopy(Copy lostCopy) {
        List<Hold> holds = findHoldsLeftWithoutCopy(lostCopy);
        holds.forEach(hold -> hold.setStatus(Status.cancelled));
        holdRepository.saveAllAndFlush(holds);

        holds.forEach(hold -> log.info("Hold {} cancelled: no copy of book {} left at library {}",
                hold.getId(), hold.getBook().getId(), hold.getLibrary().getId()));
        return holds.stream().map(Hold::getId).toList();
    }

    // The refusal and the cancellation share this rule. The copy is excluded by id rather than
    // by status so the answer is the same before and after the loss reaches the database.
    private boolean hasCopyLeftBesides(Copy copy) {
        return copyRepository.countByBookIdAndLibraryIdAndIdNotAndStatusNotAndDeletedAtIsNull(
                copy.getBook().getId(), copy.getLibrary().getId(), copy.getId(),
                net.booksnap.domain.copy.Status.lost) > 0;
    }

    private static HoldResponse toHoldResponse(Hold hold) {
        Book book = hold.getBook();
        User user = hold.getUser();

        return new HoldResponse(
                hold.getId(),
                hold.getStatus(),
                hold.getCreatedDate(),
                hold.getStartDate(),
                hold.getEndDate(),
                hold.getCopy() != null ? hold.getCopy().getId() : null,
                new HoldResponse.BookDetails(
                        book.getId(),
                        book.getTitle(),
                        book.getIsbn10(),
                        book.getIsbn13(),
                        book.getAuthors().stream()
                                .map(Author::getName)
                                .collect(Collectors.toSet())),
                new HoldResponse.UserDetails(
                        user.getId(),
                        user.getFirstName(),
                        user.getLastName(),
                        user.getEmail()));
    }
}
