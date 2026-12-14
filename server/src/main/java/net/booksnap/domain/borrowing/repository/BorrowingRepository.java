package net.booksnap.domain.borrowing.repository;

import jakarta.persistence.LockModeType;
import net.booksnap.domain.borrowing.Borrowing;
import net.booksnap.domain.borrowing.Status;
import net.booksnap.domain.dashboard.api.dto.MostBorrowedBook;
import net.booksnap.domain.dashboard.api.dto.TopReader;
import net.booksnap.domain.user.Role;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BorrowingRepository extends JpaRepository<Borrowing, Long> {
    // Hibernate rewrites every column on update: a return and a loss racing on a stale
    // 'borrowed' would overwrite each other
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Borrowing b WHERE b.id = :id")
    Optional<Borrowing> findByIdForUpdate(@Param("id") Long id);

    boolean existsByUserIdAndStatusIn(Long userId, Collection<Status> statuses);

    @Query("SELECT count(b) FROM Borrowing b WHERE b.status IN :statuses " +
           "AND (:libraryId IS NULL OR b.copy.library.id = :libraryId)")
    long countByStatusIn(@Param("statuses") Collection<Status> statuses, @Param("libraryId") Long libraryId);

    @EntityGraph(attributePaths = {"user", "copy", "copy.book"})
    @Query("""
            SELECT b FROM Borrowing b
            WHERE b.status = :status
              AND b.copy.deletedAt IS NULL
              AND b.copy.book.deletedAt IS NULL
              AND (:libraryId IS NULL OR b.copy.library.id = :libraryId)
            ORDER BY b.endDate, LOWER(b.user.lastName), LOWER(b.user.firstName), b.id
            """)
    List<Borrowing> findOldestByStatus(@Param("status") Status status,
                                       @Param("libraryId") Long libraryId,
                                       Limit limit);

    // No filter on the copy's deletedAt or status: loans of a copy since deleted or lost still happened
    @Query("""
            SELECT new net.booksnap.domain.dashboard.api.dto.MostBorrowedBook(bk.id, bk.title, count(b))
            FROM Borrowing b JOIN b.copy c JOIN c.book bk
            WHERE bk.deletedAt IS NULL
              AND b.startDate BETWEEN :from AND :to
              AND (:libraryId IS NULL OR c.library.id = :libraryId)
            GROUP BY bk.id, bk.title
            ORDER BY count(b) DESC, LOWER(bk.title), bk.id
            """)
    List<MostBorrowedBook> findMostBorrowedBooks(@Param("from") LocalDate from,
                                                 @Param("to") LocalDate to,
                                                 @Param("libraryId") Long libraryId,
                                                 Limit limit);

    // No deletedAt filter: loans of a book or copy since deleted still happened, and no book is shown
    @Query("""
            SELECT new net.booksnap.domain.dashboard.api.dto.TopReader(
                u.id, u.firstName, u.lastName, u.keyStage, u.house, count(b))
            FROM Borrowing b JOIN b.user u JOIN b.copy c
            WHERE u.role = :student
              AND b.startDate BETWEEN :from AND :to
              AND (:libraryId IS NULL OR c.library.id = :libraryId)
            GROUP BY u.id, u.firstName, u.lastName, u.keyStage, u.house
            ORDER BY count(b) DESC, LOWER(u.lastName), LOWER(u.firstName), u.id
            """)
    List<TopReader> findTopReaders(@Param("student") Role student,
                                   @Param("from") LocalDate from,
                                   @Param("to") LocalDate to,
                                   @Param("libraryId") Long libraryId,
                                   Limit limit);

    @EntityGraph(attributePaths = {"copy", "copy.book"})
    List<Borrowing> findByUserIdAndStatusInOrderByEndDateAsc(Long userId, Collection<Status> statuses);

    Optional<Borrowing> findFirstByCopyIdAndStatusIn(Long copyId, Collection<Status> statuses);

    @EntityGraph(attributePaths = {"user", "copy"})
    List<Borrowing> findByCopyIdAndStatusInOrderByEndDateAsc(Long copyId, Collection<Status> statuses);

    @EntityGraph(attributePaths = {"user", "copy"})
    List<Borrowing> findByCopyBookIdAndStatusInOrderByEndDateAsc(Long bookId, Collection<Status> statuses);

    @Query("""
            SELECT b FROM Borrowing b
            WHERE b.status IN :statuses
              AND (LOWER(b.user.firstName) LIKE LOWER(CONCAT('%', :q, '%'))
                OR LOWER(b.user.lastName) LIKE LOWER(CONCAT('%', :q, '%'))
                OR LOWER(b.user.email) LIKE LOWER(CONCAT('%', :q, '%'))
                OR CAST(b.user.id AS string) LIKE CONCAT('%', :q, '%'))
            """)
    Page<Borrowing> findByStatusInAndUserMatching(@Param("statuses") Collection<Status> statuses,
                                                  @Param("q") String q,
                                                  Pageable pageable);

    /**
     * Flips every borrowing whose return date has passed, in one statement.
     *
     * <p>The audit columns are set by hand because a bulk {@code @Modifying} query is
     * translated straight to SQL: no entity is loaded, {@code AuditingEntityListener}
     * never runs, and {@code AuditorAwareImpl} is never consulted. Left alone, the rows
     * would keep naming the librarian who registered the loan and the date they did so —
     * a change attributed to somebody who did not make it, which is worse than no
     * attribution at all. The caller passes {@code Auditable.SYSTEM_AUDITOR}, the same
     * value the auditor would have supplied off a request thread.
     */
    @Modifying
    @Query("""
            UPDATE Borrowing b
            SET b.status = :overdue,
                b.lastModifiedBy = :auditor,
                b.lastModifiedDate = :now
            WHERE b.status = :borrowed AND b.endDate < :today
            """)
    int markOverdue(@Param("borrowed") Status borrowed,
                    @Param("overdue") Status overdue,
                    @Param("today") LocalDate today,
                    @Param("auditor") String auditor,
                    @Param("now") LocalDateTime now);
}
