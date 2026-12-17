package net.booksnap.domain.user.service;

import lombok.extern.slf4j.Slf4j;
import net.booksnap.domain.auth.AuthIdentity;
import net.booksnap.domain.auth.Provider;
import net.booksnap.domain.auth.repository.AuthIdentityRepository;
import net.booksnap.domain.auth.service.TemporaryPasswordGenerator;
import net.booksnap.domain.borrowing.Borrowing;
import net.booksnap.domain.borrowing.repository.BorrowingRepository;
import net.booksnap.domain.common.dto.PagedResponse;
import net.booksnap.domain.hold.repository.HoldRepository;
import net.booksnap.domain.hold.service.HoldService;
import net.booksnap.domain.user.Role;
import net.booksnap.domain.user.User;
import net.booksnap.domain.user.UserStatusFilter;
import net.booksnap.domain.user.api.dto.ChangeRoleRequest;
import net.booksnap.domain.user.api.dto.CreateUserRequest;
import net.booksnap.domain.user.api.dto.CreatedUserResponse;
import net.booksnap.domain.user.api.dto.DeactivationPreviewResponse;
import net.booksnap.domain.user.api.dto.UpdateUserRequest;
import net.booksnap.domain.user.api.dto.UserResponse;
import net.booksnap.domain.user.repository.UserRepository;
import net.booksnap.exception.common.BadRequestException;
import net.booksnap.exception.user.AccountHasLoansInProgressException;
import net.booksnap.exception.user.AccountUsedException;
import net.booksnap.exception.user.EmailTakenException;
import net.booksnap.exception.user.UserNotFoundException;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

@Slf4j
@Service
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final AuthIdentityRepository authIdentityRepository;
    private final PasswordEncoder passwordEncoder;
    private final TemporaryPasswordGenerator temporaryPasswordGenerator;
    private final BorrowingRepository borrowingRepository;
    private final HoldRepository holdRepository;
    private final HoldService holdService;

    public UserServiceImpl(UserRepository userRepository,
                           AuthIdentityRepository authIdentityRepository,
                           PasswordEncoder passwordEncoder,
                           TemporaryPasswordGenerator temporaryPasswordGenerator,
                           BorrowingRepository borrowingRepository,
                           HoldRepository holdRepository,
                           HoldService holdService) {
        this.userRepository = userRepository;
        this.authIdentityRepository = authIdentityRepository;
        this.passwordEncoder = passwordEncoder;
        this.temporaryPasswordGenerator = temporaryPasswordGenerator;
        this.borrowingRepository = borrowingRepository;
        this.holdRepository = holdRepository;
        this.holdService = holdService;
    }

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<UserResponse> getUsers(String q, Role role, UserStatusFilter status, Pageable pageable) {
        // The order is fixed in the query: a client-supplied sort would be appended to it
        Pageable unsorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        Page<User> page = userRepository.findMatching(
                role == null ? EnumSet.allOf(Role.class) : EnumSet.of(role),
                status.includesActive(),
                status.includesDeactivated(),
                q == null ? "" : q.trim(),
                unsorted);
        if (page.isEmpty()) {
            return PagedResponse.of(page.map(user -> UserResponse.from(user, false, false)));
        }
        List<Long> ids = page.map(User::getId).getContent();
        Set<Long> withPassword = authIdentityRepository.findUserIdsWithProvider(Provider.local, ids);
        Set<Long> used = userRepository.findUsedIds(ids);
        return PagedResponse.of(page.map(user -> UserResponse.from(
                user, withPassword.contains(user.getId()), !used.contains(user.getId()))));
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse getUser(Long id) {
        return userRepository.findById(id)
                .map(this::toResponse)
                .orElseThrow(() -> new UserNotFoundException(id));
    }

    @Override
    @Transactional
    public CreatedUserResponse createUser(CreateUserRequest request) {
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new EmailTakenException();
        }

        User user = newUser(request);
        User saved = saveCatchingEmailTaken(user);

        String temporaryPassword = null;
        if (request.role() != Role.user) {
            temporaryPassword = temporaryPasswordGenerator.generate();
            attachLocalIdentity(saved, temporaryPassword);
        }

        log.info("Account {} created with role {}", saved.getId(), saved.getRole());
        return new CreatedUserResponse(UserResponse.from(saved, temporaryPassword != null, true), temporaryPassword);
    }

    @Override
    @Transactional
    public AccountUpdate updateUser(Long id, UpdateUserRequest request) {
        User user = userRepository.findById(id).orElseThrow(() -> new UserNotFoundException(id));
        if (user.getRole() == Role.user && request.keyStage() == null) {
            throw new BadRequestException("Key stage is required for a student.");
        }
        if (userRepository.existsByEmailAndIdNot(request.getEmail(), id)) {
            throw new EmailTakenException();
        }

        boolean emailChanged = !user.getEmail().equals(request.getEmail());
        user.setFirstName(request.firstName());
        user.setLastName(request.lastName());
        user.setEmail(request.getEmail());
        if (user.getRole() == Role.user) {
            user.setKeyStage(request.keyStage());
            user.setHouse(request.getHouse());
            user.setParentEmail(request.getParentEmail());
            user.setSex(request.sex() == null ? null : request.sex().name());
        }
        User saved = saveCatchingEmailTaken(user);

        log.info("Account {} updated", id);
        return new AccountUpdate(toResponse(saved), emailChanged);
    }

    @Override
    @Transactional
    public RoleChange changeRole(Long id, ChangeRoleRequest request) {
        User user = userRepository.findById(id).orElseThrow(() -> new UserNotFoundException(id));
        if (user.getRole() == request.role()) {
            return new RoleChange(toResponse(user), false);
        }
        if (request.role() == Role.user && user.getKeyStage() == null) {
            if (request.keyStage() == null) {
                throw new BadRequestException("Key stage is required for a student.");
            }
            user.setKeyStage(request.keyStage());
        }

        user.setRole(request.role());
        User saved = userRepository.saveAndFlush(user);

        log.info("Account {} role changed to {}", id, saved.getRole());
        return new RoleChange(toResponse(saved), true);
    }

    @Override
    @Transactional
    public UserResponse deactivate(Long id) {
        // Locked before the loans are checked: a loan committed in between would otherwise pass
        User user = userRepository.findByIdForUpdate(id).orElseThrow(() -> new UserNotFoundException(id));
        if (user.isDeactivated()) {
            return toResponse(user);
        }
        if (borrowingRepository.existsByUserIdAndStatusIn(id, net.booksnap.domain.borrowing.Status.ACTIVE)) {
            throw new AccountHasLoansInProgressException();
        }

        user.setIsActive(false);
        User saved = userRepository.saveAndFlush(user);
        int expiredHolds = holdService.expireAllOf(id);

        log.info("Account {} deactivated, {} holds expired", id, expiredHolds);
        return toResponse(saved);
    }

    @Override
    @Transactional
    public UserResponse reactivate(Long id) {
        User user = userRepository.findById(id).orElseThrow(() -> new UserNotFoundException(id));
        if (!user.isDeactivated()) {
            return toResponse(user);
        }

        user.setIsActive(true);
        User saved = userRepository.saveAndFlush(user);

        log.info("Account {} reactivated", id);
        return toResponse(saved);
    }

    @Override
    @Transactional
    public void deleteUser(Long id) {
        // Checked after the lock: a loan committed while waiting for it is then seen
        userRepository.lockForDeletion(id).orElseThrow(() -> new UserNotFoundException(id));
        if (!userRepository.findUsedIds(List.of(id)).isEmpty()) {
            throw new AccountUsedException();
        }
        // The identity first: auth_identity_user_id_fkey does not cascade
        authIdentityRepository.deleteAllOfUser(id);
        userRepository.deleteUnusedAccount(id);

        log.info("Account {} deleted", id);
    }

    @Override
    @Transactional(readOnly = true)
    public DeactivationPreviewResponse getDeactivationPreview(Long id) {
        if (!userRepository.existsById(id)) {
            throw new UserNotFoundException(id);
        }
        List<DeactivationPreviewResponse.LoanInProgress> loans = borrowingRepository
                .findByUserIdAndStatusInOrderByEndDateAsc(id, net.booksnap.domain.borrowing.Status.ACTIVE)
                .stream()
                .map(UserServiceImpl::toLoanInProgress)
                .toList();
        long holdsToExpire = holdRepository.countByUserIdAndStatusIn(
                id, List.of(net.booksnap.domain.hold.Status.pending, net.booksnap.domain.hold.Status.active));
        return new DeactivationPreviewResponse(loans, holdsToExpire);
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> getHouses() {
        return userRepository.findDistinctHouses();
    }

    private UserResponse toResponse(User user) {
        return UserResponse.from(
                user,
                authIdentityRepository.existsByUserIdAndProvider(user.getId(), Provider.local),
                userRepository.findUsedIds(List.of(user.getId())).isEmpty());
    }

    private static DeactivationPreviewResponse.LoanInProgress toLoanInProgress(Borrowing borrowing) {
        return new DeactivationPreviewResponse.LoanInProgress(
                borrowing.getId(),
                borrowing.getCopy().getBook().getTitle(),
                borrowing.getCopy().getIdentificationCode(),
                borrowing.getEndDate(),
                borrowing.getStatus() == net.booksnap.domain.borrowing.Status.overdue);
    }

    private static User newUser(CreateUserRequest request) {
        User user = new User();
        user.setRole(request.role());
        user.setFirstName(request.firstName());
        user.setLastName(request.lastName());
        user.setEmail(request.getEmail());
        if (request.role() == Role.user) {
            user.setKeyStage(request.keyStage());
            user.setHouse(request.getHouse());
            user.setParentEmail(request.getParentEmail());
            user.setSex(request.sex() == null ? null : request.sex().name());
        }
        return user;
    }

    private User saveCatchingEmailTaken(User user) {
        try {
            return userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            if (ex.getCause() instanceof ConstraintViolationException violation
                    && "users_email_key".equals(violation.getConstraintName())) {
                throw new EmailTakenException();
            }
            throw ex;
        }
    }

    private void attachLocalIdentity(User user, String password) {
        AuthIdentity identity = new AuthIdentity();
        identity.setUser(user);
        identity.setProvider(Provider.local);
        identity.setSubject(null);
        identity.setPasswordHash(passwordEncoder.encode(password));
        authIdentityRepository.save(identity);
    }
}
