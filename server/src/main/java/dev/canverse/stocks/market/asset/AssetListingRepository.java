package dev.canverse.stocks.market.asset;

import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class AssetListingRepository {
    private final JdbcClient jdbc;

    public List<AssetListing> listActiveAssets() {
        return jdbc.sql("""
            SELECT a.id, a.symbol, a.name, array_agg(mc.currency_code ORDER BY mc.currency_code) AS supported_currencies
            FROM market.assets a
            JOIN market.market_currencies mc ON mc.market_id = a.market_id
            WHERE a.is_active
            GROUP BY a.id
            ORDER BY a.symbol, a.id
            """)
            .query((row, index) -> new AssetListing(row.getString("id"), row.getString("symbol"), row.getString("name"),
                Arrays.asList((String[]) row.getArray("supported_currencies").getArray())))
            .list();
    }
}
