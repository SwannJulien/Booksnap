package net.booksnap.domain.demo.service;

import net.booksnap.domain.demo.DemoProperties;
import net.booksnap.domain.user.repository.UserRepository;
import net.booksnap.exception.user.DemoAccountChangeRefusedException;
import org.springframework.stereotype.Component;

@Component
public class DemoAccountGuard {

    private final DemoProperties demoProperties;
    private final UserRepository userRepository;

    public DemoAccountGuard(DemoProperties demoProperties, UserRepository userRepository) {
        this.demoProperties = demoProperties;
        this.userRepository = userRepository;
    }

    /**
     * Must run before any write and before any session is closed. A demo account is
     * recognised by its stored email only, never by its name or role: a visitor can create
     * an account that looks like one.
     */
    public void refuseChangesTo(Long userId) {
        if (!demoProperties.enabled()) {
            return;
        }
        userRepository.findById(userId)
                .filter(user -> isDemoEmail(user.getEmail()))
                .ifPresent(user -> {
                    throw new DemoAccountChangeRefusedException();
                });
    }

    private boolean isDemoEmail(String email) {
        // users.email is citext: the comparison ignores case, as the database does.
        return demoProperties.accounts().stream()
                .anyMatch(account -> account.email() != null && account.email().equalsIgnoreCase(email));
    }
}
