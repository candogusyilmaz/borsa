package dev.canverse.stocks;

import static org.springframework.data.web.config.EnableSpringDataWebSupport.PageSerializationMode.VIA_DTO;

import dev.canverse.stocks.account.auth.GoogleOAuthProperties;
import dev.canverse.stocks.account.auth.RsaKeyProperties;
import dev.canverse.stocks.market.MarketUpdaterProperties;
import dev.canverse.stocks.market.daily.DailyPriceSyncProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.web.config.EnableSpringDataWebSupport;

@SpringBootApplication
@EnableConfigurationProperties({RsaKeyProperties.class, MarketUpdaterProperties.class, GoogleOAuthProperties.class,
    DailyPriceSyncProperties.class})
@EnableSpringDataWebSupport(pageSerializationMode = VIA_DTO)
public class Server {
    public static void main(String[] args) {
        SpringApplication.run(Server.class, args);
    }
}
