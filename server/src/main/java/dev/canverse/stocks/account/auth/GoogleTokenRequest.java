package dev.canverse.stocks.account.auth;

import jakarta.validation.constraints.NotBlank;

public record GoogleTokenRequest(@NotBlank String code, String redirectUri) {}
