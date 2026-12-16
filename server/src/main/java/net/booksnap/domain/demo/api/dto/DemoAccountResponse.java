package net.booksnap.domain.demo.api.dto;

import net.booksnap.domain.demo.DemoProperties;
import net.booksnap.domain.user.Role;

public record DemoAccountResponse(Role role, String email, String password) {

    public static DemoAccountResponse from(DemoProperties.Account account) {
        return new DemoAccountResponse(account.role(), account.email(), account.password());
    }
}
