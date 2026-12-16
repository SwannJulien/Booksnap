package net.booksnap.domain.demo;

import java.util.List;

import net.booksnap.domain.user.Role;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("booksnap.demo")
public record DemoProperties(boolean enabled, List<Account> accounts) {

    public DemoProperties {
        // Constructor binding hands a missing list over as null.
        accounts = accounts == null ? List.of() : List.copyOf(accounts);
    }

    public record Account(Role role, String email, String password) {
    }
}
