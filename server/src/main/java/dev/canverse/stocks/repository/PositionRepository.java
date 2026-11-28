package dev.canverse.stocks.repository;

import dev.canverse.stocks.domain.entity.portfolio.Position;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface PositionRepository extends BaseJpaRepository<Position, Long> {
    @Query("""
            select h from Position h
            where h.portfolio.id = :portfolioId
            and h.instrument.id = :instrumentId
            and h.portfolio.user.id = :userId
            and h.currencyCode = :currencyCode
        """)
    Optional<Position> findBy(Long userId, Long portfolioId, Long instrumentId, String currencyCode);

    Optional<Position> findByIdAndPortfolioId(Long id, Long portfolioId);
}
