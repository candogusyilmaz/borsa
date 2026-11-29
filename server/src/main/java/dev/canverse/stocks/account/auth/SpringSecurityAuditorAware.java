package dev.canverse.stocks.account.auth;

import dev.canverse.stocks.account.user.User;
import java.util.Optional;
import org.springframework.data.domain.AuditorAware;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class SpringSecurityAuditorAware implements AuditorAware<User> {

    @Override
    public Optional<User> getCurrentAuditor() {
        var auth = SecurityContextHolder.getContext().getAuthentication();

        if (auth == null)
            throw new AuthenticationCredentialsNotFoundException("No user is authenticated.");

        return Optional.of((User) SecurityContextHolder.getContext().getAuthentication().getPrincipal());
    }
}
