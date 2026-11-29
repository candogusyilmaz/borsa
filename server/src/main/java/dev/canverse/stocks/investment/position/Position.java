package dev.canverse.stocks.investment.position;

import dev.canverse.stocks.investment.portfolio.Portfolio;
import dev.canverse.stocks.investment.trade.PositionCalculator;

import dev.canverse.stocks.market.asset.Asset;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Getter
@Entity
@Table(schema = "investment", name = "positions")
public class Position implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotNull
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Portfolio portfolio;

    @NotNull
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Asset asset;

    @NotNull
    @Column(nullable = false, length = 3)
    private String currencyCode;

    @PositiveOrZero
    @Column(nullable = false, precision = 38, scale = 18)
    private BigDecimal quantity;

    @PositiveOrZero
    @Column(nullable = false, precision = 38, scale = 18)
    private BigDecimal costBasis;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    protected Position() {}

    public Position(Portfolio portfolio, Asset asset, String currencyCode) {
        this.portfolio = portfolio;
        this.asset = asset;
        this.currencyCode = currencyCode;
        this.quantity = BigDecimal.ZERO;
        this.costBasis = BigDecimal.ZERO;
    }

    public void updateBalance(PositionCalculator.Balance balance) {
        this.quantity = balance.quantity();
        this.costBasis = balance.costBasis();
    }
}
