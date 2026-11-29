package dev.canverse.stocks.market;

import jakarta.persistence.*;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "market_currencies", schema = "market")
public class MarketCurrency {
    @EmbeddedId
    private MarketCurrencyId id;

    @MapsId("marketId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "market_id", nullable = false)
    private Market market;
}
