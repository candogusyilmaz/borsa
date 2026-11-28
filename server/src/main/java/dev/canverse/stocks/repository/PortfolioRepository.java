package dev.canverse.stocks.repository;

import dev.canverse.stocks.domain.entity.portfolio.Portfolio;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface PortfolioRepository extends BaseJpaRepository<Portfolio, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Portfolio p where p.id = :portfolioId and p.user.id = :userId")
    Optional<Portfolio> findOwnedForUpdate(long portfolioId, long userId);

    Optional<Portfolio> findByIdAndUserId(long portfolioId, long userId);

    @Query("SELECT p FROM Portfolio p WHERE p.user.id = :userId")
    List<Portfolio> findAllByUserId(Long userId);

    @Query("SELECT p FROM Portfolio p WHERE p.id = :portfolioId AND p.user.id = :#{principal.id}")
    Optional<Portfolio> findPortfolioByPrincipal(long portfolioId);

    @Query("SELECT COUNT(p) > 0 FROM Portfolio p WHERE p.id = :portfolioId AND p.user.id = :#{principal.id}")
    boolean isPortfolioOwnedByPrincipal(long portfolioId);

    @Query("SELECT COUNT(p) > 0 FROM Portfolio p WHERE p.id = :portfolioId AND p.user.id = :userId")
    boolean existsByUserId(long userId, long portfolioId);
}
