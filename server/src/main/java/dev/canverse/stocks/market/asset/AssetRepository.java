package dev.canverse.stocks.market.asset;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AssetRepository extends JpaRepository<Asset, Long> {
    @Query("select a.symbol from Asset a where a.market.id = :marketId")
    List<String> listSymbolsByMarketId(long marketId);
}
