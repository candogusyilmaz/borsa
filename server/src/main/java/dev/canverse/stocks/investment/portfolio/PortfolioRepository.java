package dev.canverse.stocks.investment.portfolio;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface PortfolioRepository extends JpaRepository<Portfolio, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Portfolio p where p.id = :portfolioId and p.user.id = :userId")
    Optional<Portfolio> findOwnedForUpdate(long portfolioId, long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Portfolio p where p.id = :portfolioId")
    Optional<Portfolio> findByIdForUpdate(long portfolioId);

    List<Portfolio> findByUserIdAndArchivedFalseOrderById(long userId);

    Optional<Portfolio> findByIdAndUserId(long portfolioId, long userId);
}
