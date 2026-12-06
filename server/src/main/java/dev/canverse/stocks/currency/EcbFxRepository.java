package dev.canverse.stocks.currency;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
class EcbFxRepository {
    private final JdbcClient jdbc;
    private final JdbcTemplate batches;

    Map<String, BigDecimal> ratesAt(LocalDate date) {
        return jdbc.sql("""
            SELECT r.currency_code, r.rate_per_eur
            FROM public.fx_daily_rates r
            JOIN public.currencies c ON c.code = r.currency_code AND c.is_active
            WHERE r.fixing_date = :date
            """).param("date", date).query(rs -> {
            var rates = new HashMap<String, BigDecimal>();
            while (rs.next()) {
                rates.put(rs.getString(1), rs.getBigDecimal(2));
            }
            return rates;
        });
    }

    Map<LocalDate, Map<String, BigDecimal>> ratesBetween(LocalDate first, LocalDate last) {
        return jdbc.sql("""
            SELECT f.fixing_date, r.currency_code, r.rate_per_eur
            FROM public.fx_daily_fixings f
            LEFT JOIN (
                public.fx_daily_rates r
                JOIN public.currencies c ON c.code = r.currency_code AND c.is_active
            ) ON r.fixing_date = f.fixing_date
            WHERE f.fixing_date BETWEEN :first AND :last
            """).param("first", first).param("last", last).query(rs -> {
            var stored = new HashMap<LocalDate, Map<String, BigDecimal>>();
            while (rs.next()) {
                var rates = stored.computeIfAbsent(rs.getObject(1, LocalDate.class), ignored -> new HashMap<>());
                var code = rs.getString(2);
                if (code != null) {
                    rates.put(code, rs.getBigDecimal(3));
                }
            }
            return stored;
        });
    }

    @Transactional
    public Result insertRecent(Map<LocalDate, Map<String, BigDecimal>> fixings, LocalDate expected, String sourceRef, String checksum,
        OffsetDateTime retrieved) {
        // The developer ECB importer uses the same lock. A fixing and all of its accepted rates move together.
        batches.execute("SELECT pg_advisory_xact_lock(280416, 2)");
        var supported = jdbc.sql("SELECT code FROM public.currencies WHERE code <> 'EUR'").query(String.class).set();
        var first = fixings.keySet().stream().min(LocalDate::compareTo).orElse(expected);
        var existing = jdbc.sql("""
            SELECT f.fixing_date, r.currency_code, r.rate_per_eur FROM public.fx_daily_fixings f
            LEFT JOIN public.fx_daily_rates r USING (fixing_date)
            WHERE f.fixing_date BETWEEN :first AND :last
            """).param("first", first).param("last", expected).query(rs -> {
            var stored = new HashMap<LocalDate, Map<String, BigDecimal>>();
            while (rs.next()) {
                var rates = stored.computeIfAbsent(rs.getObject(1, LocalDate.class), ignored -> new HashMap<>());
                var code = rs.getString(2);
                if (code != null) {
                    rates.put(code, rs.getBigDecimal(3));
                }
            }
            return stored;
        });

        var accepted = new TreeMap<LocalDate, Map<String, BigDecimal>>();
        int unchanged = 0;
        int conflicts = 0;
        for (var entry : fixings.entrySet()) {
            var date = entry.getKey();
            var candidate = new HashMap<>(entry.getValue());
            candidate.keySet().retainAll(supported);
            var current = existing.get(date);
            if (candidate.isEmpty()) {
                conflicts++;
            } else if (current == null) {
                accepted.put(date, candidate);
            } else if (equalRates(current, candidate)) {
                unchanged++;
            } else {
                conflicts++;
            }
        }
        if (!accepted.isEmpty()) {
            long id = jdbc.sql("""
                INSERT INTO market.data_import_batches
                    (dataset, source, source_scope, source_ref, source_sha256, retrieved_at, first_date, last_date, mapping_revision)
                VALUES ('FX_FIXINGS', 'ECB', 'EUR', :ref, :checksum, :retrieved, :first, :last, 'ecb-reference-v1') RETURNING id
                """)
                .param("ref", sourceRef)
                .param("checksum", checksum)
                .param("retrieved", retrieved)
                .param("first", accepted.firstKey())
                .param("last", accepted.lastKey())
                .query(Long.class)
                .single();
            batches.batchUpdate("INSERT INTO public.fx_daily_fixings (fixing_date, import_batch_id) VALUES (?, ?)",
                accepted.keySet().stream().map(date -> new Object[]{date, id}).toList());
            batches.batchUpdate("INSERT INTO public.fx_daily_rates (fixing_date, currency_code, rate_per_eur) VALUES (?, ?, ?)", accepted
                .entrySet()
                .stream()
                .flatMap(
                    entry -> entry.getValue().entrySet().stream().map(rate -> new Object[]{entry.getKey(), rate.getKey(), rate.getValue()}))
                .toList());
        }
        var unavailable = new TreeSet<>(supported);
        unavailable.removeAll(accepted.getOrDefault(expected, existing.getOrDefault(expected, Map.of())).keySet());
        return new Result(accepted.size(), unchanged, conflicts, String.join(",", unavailable));
    }

    private static boolean equalRates(Map<String, BigDecimal> current, Map<String, BigDecimal> incoming) {
        return current.keySet().equals(incoming.keySet())
            && current.entrySet().stream().allMatch(rate -> rate.getValue().compareTo(incoming.get(rate.getKey())) == 0);
    }

    record Result(int accepted, int unchanged, int conflicts, String unavailableCurrencies) {}
}
