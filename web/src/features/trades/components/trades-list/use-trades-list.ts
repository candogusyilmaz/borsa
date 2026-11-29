import { useState } from 'react';
import { $api } from '~/api/openapi';
import type { components } from '~/api/schema';

export type TradeRow = components['schemas']['TradeResponse'];
export type TradesScope = { portfolioId?: string; positionId?: never } | { positionId: string; portfolioId?: never };

interface TradeFilters {
  query: string;
  type: 'BUY' | 'SELL' | null;
  portfolio: string | null;
  pageSize: number;
}

const initialFilters: TradeFilters = { query: '', type: null, portfolio: null, pageSize: 10 };

export function useTradesList({ portfolioId, positionId }: TradesScope) {
  const [filters, setFilters] = useState(initialFilters);
  const [page, setPage] = useState(1);
  const trades = $api.useQuery(
    'get',
    '/api/trades',
    { params: { query: { portfolioId: portfolioId ? Number(portfolioId) : undefined } } },
    {
      enabled: !positionId
    }
  );
  const activeTrades = $api.useQuery(
    'get',
    '/api/positions/{positionId}/active-trades',
    {
      params: { path: { positionId: Number(positionId) } }
    },
    { enabled: !!positionId }
  );
  const result = positionId ? activeTrades : trades;
  const all = result.data ?? [];
  const query = filters.query.trim().toLowerCase();
  const filtered = all.filter((trade) => {
    const { assetSymbol, assetName, portfolio } = trade.position;
    return (
      (!filters.type || trade.type === filters.type) &&
      (!filters.portfolio || portfolio.id === filters.portfolio) &&
      (!query || [assetSymbol, assetName, portfolio.name].some((value) => value?.toLowerCase().includes(query)))
    );
  });
  const pages = Math.ceil(filtered.length / filters.pageSize);
  const currentPage = Math.max(1, Math.min(page, pages));
  const visible = positionId ? filtered : filtered.slice((currentPage - 1) * filters.pageSize, currentPage * filters.pageSize);

  function update(next: Partial<TradeFilters>) {
    setFilters((filters) => ({ ...filters, ...next }));
    setPage(1);
  }

  return {
    result,
    visible,
    filters,
    update,
    setPage,
    pages,
    currentPage,
    portfolioOptions: [...new Map(all.map(({ position }) => [position.portfolio.id, position.portfolio])).values()].map(({ id, name }) => ({
      value: id,
      label: name
    })),
    activeCount:
      Number(!!query) + Number(!!filters.type) + Number(!!filters.portfolio) + Number(filters.pageSize !== initialFilters.pageSize),
    reset: () => update(initialFilters),
    filteredCount: filtered.length
  };
}

export type TradesListModel = ReturnType<typeof useTradesList>;
