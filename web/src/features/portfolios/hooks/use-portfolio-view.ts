import { useState } from 'react';
import { $api } from '~/api/openapi';
import { type Position, usePositionsView } from '~/features/positions';
import { useTradesList } from '~/features/trades';
import { useEarningsOverview } from '../components/earnings-overview/use-earnings-overview';

export function usePortfolioView(portfolioId: string) {
  const report = $api.useQuery('get', '/api/portfolios/{portfolioId}', { params: { path: { portfolioId } } });
  const [selectedId, setSelectedId] = useState<string>();
  const [hoveredId, setHoveredId] = useState<string>();
  const [focusedId, setFocusedId] = useState<string>();
  const [tab, setTab] = useState<string | null>('positions');

  const openPosition = ({ id }: Position) => setSelectedId(id);
  const closePosition = () => setSelectedId(undefined);

  const positionsView = usePositionsView(portfolioId, openPosition);
  const profitByCurrency = report.data?.profitByCurrency ?? [];
  const earnings = useEarningsOverview(portfolioId, profitByCurrency);
  const trades = useTradesList({ portfolioId });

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

  return {
    portfolioId,
    name: report.data?.name,
    report,
    profitByCurrency,
    positions,
    positionsView,
    earnings,
    trades,
    openPositionCount: report.isSuccess ? positions.length : undefined,
    valuations,
    allocations,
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
