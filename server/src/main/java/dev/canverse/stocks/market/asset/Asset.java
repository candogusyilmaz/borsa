package dev.canverse.stocks.market.asset;

import dev.canverse.stocks.market.Market;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(schema = "market", name = "assets")
public class Asset {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String symbol;

    @Column(nullable = false, columnDefinition = "asset_type")
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    private AssetType type;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Market market;

    @Setter
    @Column(nullable = false)
    private boolean isActive;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    @Column(length = 12)
    private String isin;

    @Column(length = 3)
    private String quoteCurrencyCode;

    private Boolean newEntryEnabled;
    private LocalDate listedFrom;
    private LocalDate listedUntil;

    protected Asset() {}

    public enum AssetType {
        STOCK, CRYPTOCURRENCY, CURRENCY_PAIR, COMMODITY, INDEX, ETF
    }

    public Asset(String name, String symbol, AssetType type, Market market) {
        this.name = name;
        this.symbol = symbol;
        this.type = type;
        this.market = market;
        this.isActive = true;
    }
}
