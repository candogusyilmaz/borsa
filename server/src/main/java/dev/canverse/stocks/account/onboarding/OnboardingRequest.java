package dev.canverse.stocks.account.onboarding;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.hibernate.validator.constraints.Length;

public record OnboardingRequest(@NotNull @NotEmpty String dashboardName, @NotNull @Length(min = 3, max = 3) String currencyCode,
    @NotNull PortfolioSetup portfolio) {

    public record PortfolioSetup(@NotNull @NotEmpty String portfolioName, @NotNull @NotEmpty String color) {}
}
