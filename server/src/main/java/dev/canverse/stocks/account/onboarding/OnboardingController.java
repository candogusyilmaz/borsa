package dev.canverse.stocks.account.onboarding;

import dev.canverse.stocks.account.user.UserService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/onboarding")
public class OnboardingController {
    private final UserService userService;

    @GetMapping("/status")
    public boolean getOnboardingStatus() {
        return userService.getOnboardingStatus();
    }

    @PostMapping("/complete")
    public void completeOnboarding(@Valid @RequestBody OnboardingRequest request) {
        userService.completeOnboarding(request);
    }
}
