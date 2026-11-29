package dev.canverse.stocks.account.user;

import static dev.canverse.stocks.common.TransactionCallbacks.afterCommit;

import dev.canverse.stocks.account.auth.AuthenticationProvider;
import dev.canverse.stocks.account.auth.UserRegistrationRequest;
import dev.canverse.stocks.account.onboarding.OnboardingRequest;
import dev.canverse.stocks.currency.CurrencyRepository;
import dev.canverse.stocks.investment.dashboard.Dashboard;
import dev.canverse.stocks.investment.dashboard.DashboardRepository;
import dev.canverse.stocks.investment.portfolio.Portfolio;
import dev.canverse.stocks.investment.portfolio.PortfolioRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserService implements UserDetailsService {
    private static final String[] ALLOWED_DOMAINS = {"gmail.com", "yahoo.com", "hotmail.com", "outlook.com", "icloud.com"};

    private final PasswordEncoder passwordEncoder;
    private final UserRepository userRepository;
    private final PortfolioRepository portfolioRepository;
    private final DashboardRepository dashboardRepository;
    private final CurrencyRepository currencyRepository;

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        return loadUserByEmail(email).orElseThrow(() -> new UsernameNotFoundException("User not found."));
    }

    public Optional<User> loadUserByEmail(String email) throws UsernameNotFoundException {
        return userRepository.findByEmailIncludePermissions(email);
    }

    public boolean getOnboardingStatus() {
        return userRepository.findById(AuthenticationProvider.getUser().getId())
            .map(User::getOnboardingCompleted)
            .orElseThrow(() -> new IllegalArgumentException("User not found."));
    }

    @Transactional(readOnly = true)
    public UserView getMe() {
        return userRepository.findById(AuthenticationProvider.getUser().getId())
            .map(UserView::from)
            .orElseThrow(() -> new IllegalArgumentException("User not found."));
    }

    @Transactional
    public User register(UserRegistrationRequest request) {
        verifyEmailDomain(request.email());
        var normalizedEmail = request.email().trim().toLowerCase();

        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new IllegalArgumentException("A user with this email already exists.");
        }

        var user = new User(normalizedEmail, passwordEncoder.encode(request.password()));
        user.setName(request.name());
        var saved = userRepository.save(user);

        var userId = saved != null ? saved.getId() : user.getId();
        afterCommit(() -> {
            var builder = log.atInfo().addKeyValue("event", "user_registered");
            if (userId != null) {
                builder.addKeyValue("userId", String.valueOf(userId));
            }
            builder.log("User registered");
        });

        return user;
    }

    private void verifyEmailDomain(String email) {
        var domain = email.substring(email.indexOf('@') + 1);

        for (String allowedDomain : ALLOWED_DOMAINS) {
            if (domain.equalsIgnoreCase(allowedDomain)) {
                return;
            }
        }

        throw new IllegalArgumentException("Email domain is not allowed.");
    }

    public void updateLastLogin(Long userId) {
        userRepository.updateLastLoginAtById(userId);
    }

    @Transactional
    public void completeOnboarding(OnboardingRequest request) {
        var user = userRepository.findById(AuthenticationProvider.getUser().getId())
            .orElseThrow(() -> new IllegalArgumentException("User not found."));

        var portfolio = new Portfolio(user, request.portfolio().portfolioName(), request.portfolio().color());
        portfolioRepository.save(portfolio);

        var dashboard = new Dashboard(user, request.dashboardName(), currencyRepository.findByCode(request.currencyCode()));
        dashboard.setDefault(true);
        dashboard.addPortfolio(portfolio);
        dashboardRepository.save(dashboard);

        user.completeOnboarding();
        userRepository.save(user);

        var portfolioId = portfolio.getId();
        var dashboardId = dashboard.getId();
        afterCommit(() -> log.atInfo()
            .addKeyValue("event", "onboarding_completed")
            .addKeyValue("portfolioId", portfolioId)
            .addKeyValue("dashboardId", dashboardId)
            .log("User onboarding completed"));
    }
}
