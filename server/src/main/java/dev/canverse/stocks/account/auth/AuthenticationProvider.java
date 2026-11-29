package dev.canverse.stocks.account.auth;

import dev.canverse.stocks.account.user.User;

import org.springframework.security.core.context.SecurityContextHolder;

public final class AuthenticationProvider {
    public static User getUser() {
        return (User) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }
}
