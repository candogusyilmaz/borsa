package dev.canverse.stocks.currency;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/currencies")
public class CurrencyController {
    private final CurrencyRepository currencies;

    @GetMapping
    public List<SelectItem> getAllCurrencies() {
        return currencies.findAll()
            .stream()
            .map(currency -> new SelectItem(currency.getId().toString(), currency.getCode() + " - " + currency.getName()))
            .toList();
    }
}
