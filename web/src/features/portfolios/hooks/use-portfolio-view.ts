import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { $api } from '~/api/openapi';
import type { components } from '~/api/schema';
import { type Position, usePositionsView } from '~/features/positions';
import { useTradesList } from '~/features/trades';
import { useEarningsOverview } from '../components/earnings-overview/use-earnings-overview';

export function usePortfolioView(portfolioId: string) {
  const queryClient = useQueryClient();
  const report = $api.useQuery('get', '/api/portfolios/{portfolioId}', { params: { path: { portfolioId } } });
  const [selectedId, setSelectedId] = useState<string>();
  const [hoveredId, setHoveredId] = useState<string>();
  const [focusedId, setFocusedId] = useState<string>();
  const [tab, setTab] = useState<string | null>('positions');
  const [expandedAllocations, setExpandedAllocations] = useState<Record<string, boolean>>({});

  const openPosition = ({ id }: Position) => setSelectedId(id);
  const closePosition = () => setSelectedId(undefined);

  const positionsView = usePositionsView(portfolioId, openPosition);
  const profitByCurrency = report.data?.profitByCurrency ?? [];
  const earnings = useEarningsOverview(portfolioId, profitByCurrency, {
    isPending: report.isPending,
    isError: report.isError,
    isFetching: report.isFetching,
    refetch: report.refetch
  });
  const trades = useTradesList({ portfolioId });

  const cachedPortfolios = queryClient.getQueryData<components['schemas']['PortfolioSummary'][]>(['get', '/api/portfolios']);
  const cachedName = cachedPortfolios?.find((portfolio) => portfolio.id === portfolioId)?.name;

  const positions = positionsView.query.data?.positions ?? [];
  const valuations = report.data?.valuations ?? [];
  const selectedPosition = positions.find(({ id }) => id === selectedId);
  const allocations = new Map(
    valuations.flatMap(({ allocation }) =>
      allocation.map(
        ({ positionId, weightPercentage }, index) => [positionId, { weight: weightPercentage, colorIndex: index % 6 }] as const
      )
    )
  );

  function toggleAllocationExpanded(currencyCode: string) {
    setExpandedAllocations((current) => ({ ...current, [currencyCode]: !current[currencyCode] }));
  }

  return {
    portfolioId,
    name: report.data?.name ?? cachedName,
    report,
    profitByCurrency,
    positions,
    positionsView,
    earnings,
    trades,
    openPositionCount: positionsView.query.isSuccess ? positions.length : undefined,
    valuations,
    allocations,
    expandedAllocations,
    toggleAllocationExpanded,
    highlight: { id: hoveredId ?? focusedId, onHover: setHoveredId, onFocus: setFocusedId },
    tab,
    setTab,
    selectedPosition,
    selectedWeight: selectedPosition ? allocations.get(selectedPosition.id)?.weight : undefined,
    openPosition,
    closePosition
  };
}

export type PortfolioViewModel = ReturnType<typeof usePortfolioView>;
