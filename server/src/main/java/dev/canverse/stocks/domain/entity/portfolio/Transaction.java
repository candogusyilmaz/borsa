package dev.canverse.stocks.domain.entity.portfolio;

import com.fasterxml.jackson.annotation.JsonManagedReference;
import dev.canverse.stocks.domain.valueobject.TransactionMetadata;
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
@Table(schema = "portfolio", name = "transactions")
public class Transaction implements Serializable {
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
    private BigDecimal newQuantity;

    @PositiveOrZero
    @Column(nullable = false, precision = 38, scale = 18)
    private BigDecimal newTotal;

    @NotNull
    @Column(nullable = false)
    private Instant actionDate;

    @Setter
    @JdbcTypeCode(SqlTypes.JSON)
    private TransactionMetadata metadata = new TransactionMetadata();

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    @JsonManagedReference
    @OneToOne(mappedBy = "transaction", cascade = CascadeType.ALL)
    @JoinColumn(name = "id", referencedColumnName = "transaction_id")
    private TransactionPerformance performance;

    protected Transaction() {}

    public Transaction(Position position, Type type, BigDecimal quantity, BigDecimal price, Instant actionDate) {
        this.position = position;
        this.type = type;
        this.quantity = quantity;
        this.price = price;
        this.commission = BigDecimal.ZERO;
        this.actionDate = actionDate;
    }

    public void updateProjection(PositionCalculator.Result result) {
        this.newQuantity = result.balance().quantity();
        this.newTotal = result.balance().costBasis();
        if (type == Type.SELL) {
            if (performance == null) {
                performance = new TransactionPerformance(this, result.realizedProfit(), result.returnPercentage());
            } else {
                performance.update(result.realizedProfit(), result.returnPercentage());
            }
        }
    }

    public enum Type {
        BUY, SELL
    }

    public BigDecimal getTotal() {
        return this.price.multiply(this.quantity);
    }
}
