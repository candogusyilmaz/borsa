package dev.canverse.stocks.investment.dashboard;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DashboardRepository extends JpaRepository<Dashboard, Long> {
    @Query("select d from Dashboard d where d.isDefault = true and d.user.id = :userId")
    Dashboard findDefaultByUserId(long userId);

    @EntityGraph(attributePaths = "currency")
    Optional<Dashboard> findByIdAndUserId(long id, long userId);

    @Query("""
        select new dev.canverse.stocks.investment.dashboard.DashboardSummary(cast(d.id as string), d.name, d.isDefault)
        from Dashboard d where d.user.id = :userId order by d.id
        """)
    List<DashboardSummary> listOwnedDashboards(long userId);
}
