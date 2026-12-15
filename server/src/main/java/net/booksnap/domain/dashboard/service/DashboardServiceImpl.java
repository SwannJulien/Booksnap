package net.booksnap.domain.dashboard.service;

import net.booksnap.domain.book.repository.BookRepository;
import net.booksnap.domain.borrowing.Borrowing;
import net.booksnap.domain.borrowing.repository.BorrowingRepository;
import net.booksnap.domain.copy.Status;
import net.booksnap.domain.copy.repository.CopyRepository;
import net.booksnap.domain.dashboard.StatisticsPeriod;
import net.booksnap.domain.dashboard.api.dto.BookStatisticsResponse;
import net.booksnap.domain.dashboard.api.dto.DashboardCountersResponse;
import net.booksnap.domain.dashboard.api.dto.OverdueLoansResponse;
import net.booksnap.domain.dashboard.api.dto.OverdueLoansResponse.Borrower;
import net.booksnap.domain.dashboard.api.dto.OverdueLoansResponse.OverdueLoan;
import net.booksnap.domain.dashboard.api.dto.ReaderStatisticsResponse;
import net.booksnap.domain.hold.repository.HoldRepository;
import net.booksnap.domain.library.repository.LibraryRepository;
import net.booksnap.domain.user.Role;
import net.booksnap.domain.user.User;
import net.booksnap.domain.user.repository.UserRepository;
import net.booksnap.exception.library.LibraryNotFoundException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class DashboardServiceImpl implements DashboardService {

    private static final int OVERDUE_LOANS_SHOWN = 10;
    private static final int BOOKS_SHOWN = 10;
    private static final int READERS_SHOWN = 10;

    private final LibraryRepository libraryRepository;
    private final CopyRepository copyRepository;
    private final BorrowingRepository borrowingRepository;
    private final HoldRepository holdRepository;
    private final BookRepository bookRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    public DashboardServiceImpl(LibraryRepository libraryRepository,
                                CopyRepository copyRepository,
                                BorrowingRepository borrowingRepository,
                                HoldRepository holdRepository,
                                BookRepository bookRepository,
                                UserRepository userRepository,
                                Clock clock) {
        this.libraryRepository = libraryRepository;
        this.copyRepository = copyRepository;
        this.borrowingRepository = borrowingRepository;
        this.holdRepository = holdRepository;
        this.bookRepository = bookRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Override
    public DashboardCountersResponse getCounters(Long libraryId) {
        requireKnownLibrary(libraryId);
        return new DashboardCountersResponse(
                copyRepository.countLiveByStatusIn(Status.OWNED, libraryId),
                copyRepository.countLiveByStatusIn(Status.ON_THE_SHELF, libraryId),
                borrowingRepository.countByStatusIn(net.booksnap.domain.borrowing.Status.ACTIVE, libraryId),
                borrowingRepository.countByStatusIn(List.of(net.booksnap.domain.borrowing.Status.overdue), libraryId),
                holdRepository.countByStatus(net.booksnap.domain.hold.Status.pending, libraryId),
                holdRepository.countByStatus(net.booksnap.domain.hold.Status.active, libraryId));
    }

    @Override
    public OverdueLoansResponse getOverdueLoans(Long libraryId) {
        requireKnownLibrary(libraryId);
        var overdue = net.booksnap.domain.borrowing.Status.overdue;
        return new OverdueLoansResponse(
                borrowingRepository.countByStatusIn(List.of(overdue), libraryId),
                borrowingRepository.findOldestByStatus(overdue, libraryId, Limit.of(OVERDUE_LOANS_SHOWN))
                        .stream()
                        .map(DashboardServiceImpl::toOverdueLoan)
                        .toList());
    }

    @Override
    public BookStatisticsResponse getBookStatistics(StatisticsPeriod period, Long libraryId) {
        requireKnownLibrary(libraryId);
        LocalDate today = LocalDate.now(clock);
        LocalDate from = period.startOn(today);
        return new BookStatisticsResponse(
                borrowingRepository.findMostBorrowedBooks(from, today, libraryId, Limit.of(BOOKS_SHOWN)),
                bookRepository.countNotBorrowedBooks(Status.OWNED, from, today, libraryId),
                bookRepository.findLeastBorrowedBooks(Status.OWNED, from, today, libraryId, Limit.of(BOOKS_SHOWN)));
    }

    @Override
    public ReaderStatisticsResponse getReaderStatistics(StatisticsPeriod period, Long libraryId) {
        requireKnownLibrary(libraryId);
        LocalDate today = LocalDate.now(clock);
        LocalDate from = period.startOn(today);
        return new ReaderStatisticsResponse(
                borrowingRepository.findTopReaders(Role.user, from, today, libraryId, Limit.of(READERS_SHOWN)),
                userRepository.findHouseStatistics(Role.user, from, today, libraryId),
                userRepository.findKeyStageStatistics(Role.user, from, today, libraryId));
    }

    private void requireKnownLibrary(Long libraryId) {
        if (libraryId != null && !libraryRepository.existsById(libraryId)) {
            throw new LibraryNotFoundException(libraryId);
        }
    }

    private static OverdueLoan toOverdueLoan(Borrowing borrowing) {
        User user = borrowing.getUser();
        return new OverdueLoan(
                borrowing.getId(),
                borrowing.getEndDate(),
                borrowing.getCopy().getBook().getTitle(),
                borrowing.getCopy().getIdentificationCode(),
                new Borrower(user.getId(), user.getFirstName(), user.getLastName(),
                        user.getKeyStage(), user.getHouse()));
    }
}
