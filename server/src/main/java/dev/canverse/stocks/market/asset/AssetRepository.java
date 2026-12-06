package dev.canverse.stocks.market.asset;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AssetRepository extends JpaRepository<Asset, Long> {
    @Query("select a from Asset a join fetch a.market m where m.code = :marketCode and a.symbol = :symbol")
    Optional<Asset> findByMarketCodeAndSymbol(String marketCode, String symbol);

    @Query("select a from Asset a join fetch a.market where a.id = :assetId")
    Optional<Asset> findWithMarketById(long assetId);
}
