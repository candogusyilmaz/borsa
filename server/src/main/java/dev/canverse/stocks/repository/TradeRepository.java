package dev.canverse.stocks.repository;

import dev.canverse.stocks.domain.entity.portfolio.Transaction;
import dev.canverse.stocks.repository.custom.TradeRepositoryCustom;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.stereotype.Repository;

@Repository
public interface TradeRepository extends BaseJpaRepository<Transaction, Long>, TradeRepositoryCustom {
    @EntityGraph(attributePaths = "performance")
    List<Transaction> findAllByPositionId(long positionId);
}
