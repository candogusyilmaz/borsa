package dev.canverse.stocks.service.portfolio.model.statistics;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record DailyChange(BigDecimal currentValue, BigDecimal previousValue, BigDecimal percentageChange, String currencyCode) {}
