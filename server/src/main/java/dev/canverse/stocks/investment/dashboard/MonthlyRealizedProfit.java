package dev.canverse.stocks.investment.dashboard;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record MonthlyRealizedProfit(BigDecimal currentMonth, BigDecimal previousMonth, BigDecimal changePercentage) {}
