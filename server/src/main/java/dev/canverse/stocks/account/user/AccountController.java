package dev.canverse.stocks.account.user;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/account")
public class AccountController {
    private final UserService userService;

    @GetMapping("/me")
    public UserView getMyAccount() {
        return userService.getMe();
    }
}
