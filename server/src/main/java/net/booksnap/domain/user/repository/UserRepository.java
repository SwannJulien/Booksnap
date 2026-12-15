package net.booksnap.domain.user.repository;

import jakarta.persistence.LockModeType;
import net.booksnap.domain.dashboard.api.dto.HouseStatistics;
import net.booksnap.domain.dashboard.api.dto.KeyStageStatistics;
import net.booksnap.domain.user.Role;
import net.booksnap.domain.user.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface UserRepository extends JpaRepository<User, Long> {
    @Query("""
            SELECT u FROM User u
            WHERE u.isActive = true
              AND (LOWER(u.firstName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(u.lastName) LIKE LOWER(CONCAT('%', :query, '%'))
                OR LOWER(u.email) LIKE LOWER(CONCAT('%', :query, '%')))
            """)
    List<User> searchActiveUsers(@Param("query") String query);

    /**
     * Ordered here rather than through the {@code Pageable}: PostgreSQL sorts the nulls of an
     * ascending order last, which is where accounts without a name belong. The email, unique,
     * makes the order total.
     *
     * <p>Takes no nullable parameter, so the caller expands "any role" into every role. A
     * null enum parameter has no type for PostgreSQL to infer under {@code stringtype=unspecified}.
     * {@code is_active} is nullable: a null counts as deactivated, so the two flags partition all rows.
     */
    @Query("""
            SELECT u FROM User u
            WHERE u.role IN :roles
              AND ((:includeActive = true AND u.isActive = true)
                OR (:includeDeactivated = true AND (u.isActive IS NULL OR u.isActive = false)))
              AND (LOWER(u.firstName) LIKE LOWER(CONCAT('%', :q, '%'))
                OR LOWER(u.lastName) LIKE LOWER(CONCAT('%', :q, '%'))
                OR LOWER(u.email) LIKE LOWER(CONCAT('%', :q, '%')))
            ORDER BY u.lastName, u.firstName, u.email
            """)
    Page<User> findMatching(@Param("roles") Collection<Role> roles,
                            @Param("includeActive") boolean includeActive,
                            @Param("includeDeactivated") boolean includeDeactivated,
                            @Param("q") String q,
                            Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") Long id);

    /**
     * Taken before a loan or a hold is written for the account. The foreign key of that insert
     * only locks the row FOR KEY SHARE, which a concurrent deactivation does not wait for.
     */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT u FROM User u WHERE u.id = :id")
    Optional<User> findByIdForShare(@Param("id") Long id);

    // FOR UPDATE, not the FOR NO KEY UPDATE that @Lock(PESSIMISTIC_WRITE) gives: only it blocks
    // the FOR KEY SHARE of a borrowing insert, which the delete would otherwise cascade away.
    @Query(value = "SELECT id FROM users WHERE id = :id FOR UPDATE", nativeQuery = true)
    Optional<Long> lockForDeletion(@Param("id") Long id);

    // Native: notification has no entity
    @Query(value = """
            SELECT u.id FROM users u
            WHERE u.id IN (:ids)
              AND (u.last_login IS NOT NULL
                OR EXISTS (SELECT 1 FROM borrowing b WHERE b.user_id = u.id)
                OR EXISTS (SELECT 1 FROM hold h WHERE h.user_id = u.id)
                OR EXISTS (SELECT 1 FROM notification n WHERE n.user_id = u.id))
            """, nativeQuery = true)
    Set<Long> findUsedIds(@Param("ids") Collection<Long> ids);

    @Modifying
    @Query("DELETE FROM User u WHERE u.id = :id")
    int deleteUnusedAccount(@Param("id") Long id);

    Optional<User> findByEmail(String email);

    // citext + stringtype=unspecified: ignores case
    boolean existsByEmail(String email);

    // citext + stringtype=unspecified: ignores case
    boolean existsByEmailAndIdNot(String email, Long id);

    @Query("""
            SELECT MIN(u.house) FROM User u
            WHERE TRIM(u.house) <> ''
            GROUP BY LOWER(u.house)
            ORDER BY MIN(u.house)
            """)
    List<String> findDistinctHouses();

    /**
     * Loans count every student, deactivated ones included, while the headcount counts only the
     * active ones: hence the outer joins and the two counts. A loan from another library keeps its
     * borrowing row but finds no copy, so loans are counted on the copy.
     * No deletedAt filter: loans of a book or copy since deleted still happened, and no book is shown.
     */
    @Query("""
            SELECT new net.booksnap.domain.dashboard.api.dto.HouseStatistics(
                MIN(u.house), count(c), count(DISTINCT CASE WHEN u.isActive = true THEN u.id END))
            FROM User u
            LEFT JOIN Borrowing b ON b.user = u AND b.startDate BETWEEN :from AND :to
            LEFT JOIN Copy c ON c = b.copy AND (:libraryId IS NULL OR c.library.id = :libraryId)
            WHERE u.role = :student AND TRIM(u.house) <> ''
            GROUP BY LOWER(u.house)
            HAVING count(DISTINCT CASE WHEN u.isActive = true THEN u.id END) > 0
            ORDER BY count(c) * 1.0 / count(DISTINCT CASE WHEN u.isActive = true THEN u.id END) DESC,
                     count(c) DESC, LOWER(MIN(u.house))
            """)
    List<HouseStatistics> findHouseStatistics(@Param("student") Role student,
                                              @Param("from") LocalDate from,
                                              @Param("to") LocalDate to,
                                              @Param("libraryId") Long libraryId);

    @Query("""
            SELECT new net.booksnap.domain.dashboard.api.dto.KeyStageStatistics(
                u.keyStage, count(c), count(DISTINCT CASE WHEN u.isActive = true THEN u.id END))
            FROM User u
            LEFT JOIN Borrowing b ON b.user = u AND b.startDate BETWEEN :from AND :to
            LEFT JOIN Copy c ON c = b.copy AND (:libraryId IS NULL OR c.library.id = :libraryId)
            WHERE u.role = :student AND u.keyStage IS NOT NULL
            GROUP BY u.keyStage
            HAVING count(DISTINCT CASE WHEN u.isActive = true THEN u.id END) > 0
            ORDER BY count(c) * 1.0 / count(DISTINCT CASE WHEN u.isActive = true THEN u.id END) DESC,
                     count(c) DESC, u.keyStage
            """)
    List<KeyStageStatistics> findKeyStageStatistics(@Param("student") Role student,
                                                    @Param("from") LocalDate from,
                                                    @Param("to") LocalDate to,
                                                    @Param("libraryId") Long libraryId);

    /**
     * Whether anyone at all can administer the application. Read at startup by
     * {@code AdminBootstrapRunner}: false is what opens the bootstrap door, and the row
     * this bootstrap writes is what closes it again for every later start.
     *
     * <p>Deliberately blind to {@code is_active}: a deactivated administrator still
     * counts. Someone who suspended the last admin account did so on purpose, and a
     * restart must not hand out a fresh one behind their back.
     */
    boolean existsByRole(Role role);

}
