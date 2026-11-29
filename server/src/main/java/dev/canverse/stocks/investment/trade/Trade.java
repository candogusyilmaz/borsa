package dev.canverse.stocks.investment.trade;

import dev.canverse.stocks.investment.position.Position;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(schema = "investment", name = "trades")
public class Trade implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotNull
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Position position;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Type type;

    @Positive
    @Column(nullable = false, precision = 38, scale = 18)
    private BigDecimal quantity;

    @Positive
    @Column(nullable = false, precision = 38, scale = 18)
    private BigDecimal price;

    @PositiveOrZero
    @Column(nullable = false, precision = 38, scale = 18)
    private BigDecimal commission;

    @PositiveOrZero
    @Column(nullable = false, precision = 38, scale = 18)
    private BigDecimal postTradeQuantity;

    @PositiveOrZero
    @Column(nullable = false, precision = 38, scale = 18)
    private BigDecimal postTradeCostBasis;

    @NotNull
    @Column(nullable = false)
    private Instant executedAt;

    @Setter
    @JdbcTypeCode(SqlTypes.JSON)
    private TradeMetadata metadata = new TradeMetadata();

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant recordedAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    @Column(precision = 38, scale = 18)
    private BigDecimal realizedProfit;

    @Column(columnDefinition = "numeric")
    private BigDecimal realizedReturnPercentage;

    @Enumerated(EnumType.STRING)
    private PerformanceCategory performanceCategory;

    private Instant performanceCreatedAt;

    protected Trade() {}

    public Trade(Position position, Type type, BigDecimal quantity, BigDecimal price, Instant executedAt) {
        this.position = position;
        this.type = type;
        this.quantity = quantity;
        this.price = price;
        this.commission = BigDecimal.ZERO;
        this.executedAt = executedAt;
    }

    public void updateProjection(PositionCalculator.Result result) {
        this.postTradeQuantity = result.balance().quantity();
        this.postTradeCostBasis = result.balance().costBasis();
        if (type == Type.SELL) {
            this.realizedProfit = result.realizedProfit();
            this.realizedReturnPercentage = result.returnPercentage();
            this.performanceCategory = realizedReturnPercentage == null ? null : PerformanceCategory.forReturn(realizedReturnPercentage);
            if (performanceCreatedAt == null) {
                this.performanceCreatedAt = Instant.now();
            }
        }
    }

    public enum Type {
        BUY, SELL
    }

    private enum PerformanceCategory {
        EXCELLENT, GOOD, MODERATE, POOR;

        static PerformanceCategory forReturn(BigDecimal percentage) {
            if (percentage.compareTo(BigDecimal.valueOf(20)) > 0) {
                return EXCELLENT;
            }
            if (percentage.compareTo(BigDecimal.TEN) >= 0) {
                return GOOD;
            }
            return percentage.signum() >= 0 ? MODERATE : POOR;
        }
    }
}
