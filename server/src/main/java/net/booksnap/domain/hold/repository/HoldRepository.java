package net.booksnap.domain.hold.repository;

import jakarta.persistence.LockModeType;
import net.booksnap.domain.hold.Hold;
import net.booksnap.domain.hold.Status;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface HoldRepository extends JpaRepository<Hold, Long> {

    // Mirrors BorrowingRepository#findByStatusInAndUserMatching, so the holds list can
    // be searched by the same student fields as the loans list
    @Query("""
            SELECT h FROM Hold h
            WHERE h.status IN :statuses
              AND (LOWER(h.user.firstName) LIKE LOWER(CONCAT('%', :q, '%'))
                OR LOWER(h.user.lastName) LIKE LOWER(CONCAT('%', :q, '%'))
                OR LOWER(h.user.email) LIKE LOWER(CONCAT('%', :q, '%'))
                OR CAST(h.user.id AS string) LIKE CONCAT('%', :q, '%'))
            """)
    Page<Hold> findByStatusInAndUserMatching(@Param("statuses") Collection<Status> statuses,
                                             @Param("q") String q,
                                             Pageable pageable);

    @Query("SELECT count(h) FROM Hold h WHERE h.status = :status " +
           "AND (:libraryId IS NULL OR h.library.id = :libraryId)")
    long countByStatus(@Param("status") Status status, @Param("libraryId") Long libraryId);

    // Queue head: the student who has been waiting longest for this book at this library
    Optional<Hold> findFirstByBookIdAndLibraryIdAndStatusOrderByCreatedDateAsc(Long bookId, Long libraryId, Status status);

    @EntityGraph(attributePaths = {"user"})
    List<Hold> findByBookIdAndLibraryIdAndStatusOrderByCreatedDateAsc(Long bookId, Long libraryId, Status status);

    // The hold a copy is currently being kept for, so its owner can still borrow it
    Optional<Hold> findFirstByCopyIdAndStatus(Long copyId, Status status);

    // Pending holds that waited too long without ever getting a copy
    List<Hold> findByStatusAndCreatedDateBefore(Status status, LocalDateTime cutoff);

    // Active holds whose last pickup day is behind us: end_date itself is still in time
    @Query("SELECT h.id FROM Hold h WHERE h.status = :status AND h.endDate < :today ORDER BY h.endDate, h.id")
    List<Long> findIdsByStatusAndEndDateBefore(@Param("status") Status status, @Param("today") LocalDate today);

    // A user may only queue once per book (mirrors the uq_hold_one_active_per_user_book index)
    boolean existsByUserIdAndBookIdAndStatusIn(Long userId, Long bookId, List<Status> statuses);

    // Size of the pending queue for a book at a library, used to report a new hold's position
    long countByBookIdAndLibraryIdAndStatus(Long bookId, Long libraryId, Status status);

    long countByUserIdAndStatusIn(Long userId, Collection<Status> statuses);

    // Hibernate locks these rows one by one after an unlocked read: the caller refreshes them
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Hold> findByUserIdAndStatusInOrderByCreatedDateAsc(Long userId, Collection<Status> statuses);

    @EntityGraph(attributePaths = {"user", "copy"})
    List<Hold> findByCopyIdAndStatusInOrderByCreatedDateAsc(Long copyId, Collection<Status> statuses);

    @EntityGraph(attributePaths = {"user", "copy"})
    List<Hold> findByBookIdAndStatusInOrderByCreatedDateAsc(Long bookId, Collection<Status> statuses);
}
