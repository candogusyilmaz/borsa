package dev.canverse.stocks.currency;

import org.springframework.web.service.annotation.GetExchange;

public interface ForexWebClient {
    @GetExchange("/v1/latest?base=USD")
    ForexRate getForexRates();
}
