package dev.canverse.stocks.investment.trade;

import dev.canverse.stocks.investment.trade.InvestmentLedger.Execution;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class TradeLedgerRepository {
    private final JdbcClient jdbc;

    public Map<Long, List<Execution>> findTradesByPositionIds(Collection<Long> positionIds) {
        if (positionIds.isEmpty()) {
            return Map.of();
        }
        return jdbc.sql("""
            SELECT id, position_id, type, quantity, price, commission, executed_at
            FROM investment.trades
            WHERE position_id IN (:positionIds)
            """).param("positionIds", positionIds).query(rs -> {
            var map = new HashMap<Long, List<Execution>>();
            while (rs.next()) {
                map.computeIfAbsent(rs.getLong("position_id"), ignored -> new ArrayList<>())
                    .add(new Execution(rs.getLong("id"), rs.getObject("executed_at", OffsetDateTime.class).toInstant(),
                        Trade.Type.valueOf(rs.getString("type")), rs.getBigDecimal("quantity"), rs.getBigDecimal("price"),
                        rs.getBigDecimal("commission")));
            }
            return map;
        });
    }

}
