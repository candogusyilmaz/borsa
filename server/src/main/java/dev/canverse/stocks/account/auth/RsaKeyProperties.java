package dev.canverse.stocks.account.auth;

import jakarta.validation.constraints.NotNull;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "rsa")
public class RsaKeyProperties {
    @NotNull
    private RSAPublicKey publicKey;
    @NotNull
    private RSAPrivateKey privateKey;
}
