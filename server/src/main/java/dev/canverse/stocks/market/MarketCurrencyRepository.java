package dev.canverse.stocks.market;

import org.springframework.data.jpa.repository.JpaRepository;

import org.springframework.stereotype.Repository;

@Repository
public interface MarketCurrencyRepository extends JpaRepository<MarketCurrency, MarketCurrencyId> {}
