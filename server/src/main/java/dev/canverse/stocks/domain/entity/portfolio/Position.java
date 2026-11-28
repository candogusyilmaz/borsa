package dev.canverse.stocks.domain.entity.portfolio;

import dev.canverse.stocks.domain.entity.instrument.Instrument;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Getter
@Entity
@Table(schema = "portfolio", name = "positions")
public class Position implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotNull
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Portfolio portfolio;

    @NotNull
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Instrument instrument;

    @NotNull
    @Column(nullable = false, length = 3)
    private String currencyCode;

    @PositiveOrZero
    @Column(nullable = false, precision = 38, scale = 18)
    private BigDecimal quantity;

    @PositiveOrZero
    @Column(nullable = false, precision = 38, scale = 18)
    private BigDecimal total;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    @OrderBy("id DESC")
    @OneToMany(mappedBy = "position", cascade = CascadeType.ALL, fetch = FetchType.LAZY, orphanRemoval = true)
    private List<PositionDailySnapshot> dailySnapshots = new ArrayList<>();

    protected Position() {}

    public Position(Portfolio portfolio, Instrument instrument, String currencyCode) {
        this.portfolio = portfolio;
        this.instrument = instrument;
        this.currencyCode = currencyCode;
        this.quantity = BigDecimal.ZERO;
        this.total = BigDecimal.ZERO;
    }

    public void updateBalance(PositionCalculator.Balance balance) {
        this.quantity = balance.quantity();
        this.total = balance.costBasis();
    }
}
