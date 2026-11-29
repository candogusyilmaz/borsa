package dev.canverse.stocks.investment.position;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PositionRepository extends JpaRepository<Position, Long> {
    Optional<Position> findByPortfolioIdAndAssetIdAndCurrencyCode(long portfolioId, long assetId, String currencyCode);
}
