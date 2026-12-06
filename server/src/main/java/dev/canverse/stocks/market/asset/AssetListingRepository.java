package dev.canverse.stocks.market.asset;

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
            SELECT a.id, a.symbol, a.name, a.type, m.code AS market_code, a.quote_currency_code
            FROM market.assets a
            JOIN market.markets m ON m.id = a.market_id
            WHERE a.is_active AND m.is_active AND a.new_entry_enabled IS TRUE AND a.quote_currency_code IS NOT NULL
              AND (a.listed_from IS NULL OR a.listed_from <= (now() AT TIME ZONE m.timezone)::date)
              AND (a.listed_until IS NULL OR a.listed_until > (now() AT TIME ZONE m.timezone)::date)
            ORDER BY a.symbol, a.id
            """)
            .query((row, index) -> new AssetListing(row.getString("id"), row.getString("symbol"), row.getString("name"),
                row.getString("market_code"), Asset.AssetType.valueOf(row.getString("type")), row.getString("quote_currency_code")))
            .list();
    }
}
