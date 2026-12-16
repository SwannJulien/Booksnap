package net.booksnap.domain.user.api;

import net.booksnap.domain.auth.service.AuthenticatedUser;
import net.booksnap.domain.auth.service.SessionInvalidator;
import net.booksnap.domain.book.KeyStage;
import net.booksnap.domain.demo.service.DemoAccountGuard;
import net.booksnap.domain.user.Role;
import net.booksnap.domain.user.User;
import net.booksnap.domain.user.api.dto.UserResponse;
import net.booksnap.domain.user.repository.UserRepository;
import net.booksnap.domain.user.service.UserService;
import net.booksnap.exception.GlobalExceptionHandler;
import net.booksnap.exception.user.AccountHasLoansInProgressException;
import net.booksnap.exception.user.UserNotFoundException;
import net.booksnap.exception.user.DemoAccountChangeRefusedException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Standalone MockMvc, like {@code UserControllerRoleTest}: authorization lives in the
 * filter chain and is covered by {@code ApiAuthorizationMatrixTest}.
 */
class UserControllerDeactivationTest {

    private static final Long ID = 42L;
    private static final Long CALLER_ID = 7L;

    private UserService userService;
    private SessionInvalidator sessionInvalidator;
    private DemoAccountGuard demoAccountGuard;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        demoAccountGuard = mock(DemoAccountGuard.class);
        userService = mock(UserService.class);
        sessionInvalidator = mock(SessionInvalidator.class);
        UserController controller = new UserController(mock(UserRepository.class), userService, sessionInvalidator,
                demoAccountGuard);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(caller(), null, List.of()));
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("feat-09: an open session is closed on deactivation (after the service)")
    void closesTheSessionsAfterTheService() throws Exception {
        when(userService.deactivate(ID)).thenReturn(account());

        mockMvc.perform(post(url(ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ID));

        InOrder order = inOrder(userService, sessionInvalidator);
        order.verify(userService).deactivate(ID);
        order.verify(sessionInvalidator).invalidateAllOf(ID);
    }

    @Test
    @DisplayName("feat-09: an open session is closed on deactivation (not when the account is unknown)")
    void keepsTheSessionsWhenTheAccountIsUnknown() throws Exception {
        when(userService.deactivate(ID)).thenThrow(new UserNotFoundException(ID));

        mockMvc.perform(post(url(ID)))
                .andExpect(status().isNotFound());

        verify(sessionInvalidator, never()).invalidateAllOf(any());
    }

    @Test
    @DisplayName("feat-09: an open session is closed on deactivation (not when the account has loans in progress)")
    void keepsTheSessionsWhenTheAccountHasLoansInProgress() throws Exception {
        when(userService.deactivate(ID)).thenThrow(new AccountHasLoansInProgressException());

        mockMvc.perform(post(url(ID)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This account has loans in progress."));

        verify(sessionInvalidator, never()).invalidateAllOf(any());
    }

    @Test
    @DisplayName("feat-09: an open session is closed on deactivation (not on the caller's own account)")
    void keepsTheSessionsOnTheCallersOwnAccount() throws Exception {
        mockMvc.perform(post(url(CALLER_ID)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You cannot deactivate your own account."));

        verify(userService, never()).deactivate(any());
        verify(sessionInvalidator, never()).invalidateAllOf(any());
    }

    @Test
    @DisplayName("a demo account is refused with 423 before the service and before any session is closed")
    void refusesADemoAccountBeforeAnyWrite() throws Exception {
        doThrow(new DemoAccountChangeRefusedException()).when(demoAccountGuard).refuseChangesTo(ID);

        mockMvc.perform(post(url(ID)))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.message").value("Demo accounts cannot be changed."));

        verify(userService, never()).deactivate(any());
        verify(sessionInvalidator, never()).invalidateAllOf(any());
    }

    @Test
    @DisplayName("a demo account cannot be deleted: 423 before the service")
    void refusesToDeleteADemoAccount() throws Exception {
        doThrow(new DemoAccountChangeRefusedException()).when(demoAccountGuard).refuseChangesTo(ID);

        mockMvc.perform(delete("/api/v1/users/" + ID))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.message").value("Demo accounts cannot be changed."));

        verify(userService, never()).deleteUser(any());
    }

    private static String url(Long id) {
        return "/api/v1/users/" + id + "/deactivate";
    }

    private static UserResponse account() {
        return new UserResponse(ID, "Clara", "Dupont", "clara.dupont@example.com", Role.user, false,
                KeyStage.ks_1, null, null, null, true, false);
    }

    private static AuthenticatedUser caller() {
        User user = new User();
        user.setId(CALLER_ID);
        user.setEmail("alice.martin@example.com");
        user.setRole(Role.admin);
        return new AuthenticatedUser(user, "$2a$10$irrelevant");
    }
}
