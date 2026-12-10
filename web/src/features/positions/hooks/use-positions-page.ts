import { useLingui } from '@lingui/react/macro';
import { useState } from 'react';
import { useInlineInspector } from '~/shared/hooks/use-is-mobile';
import { getPositionsPageData, type PositionOrder } from '../positions-page-data';
import { usePositions } from './use-positions';
import type { Position } from './use-positions-view';

export function usePositionsPage() {
  const all = usePositions();
  const { i18n } = useLingui();
  const inlineDetails = useInlineInspector();
  const [search, setSearch] = useState('');
  const [portfolioId, setPortfolioId] = useState<string | null>(null);
  const [order, setOrder] = useState<PositionOrder>('value');
  const [inlineId, setInlineId] = useState<string | null>();
  const [overlayId, setOverlayId] = useState<string>();
  const scoped = usePositions(portfolioId ?? undefined, portfolioId != null);
  const query = portfolioId == null ? all : scoped;
  const valuations = query.data?.valuations ?? [];
  const positions = getPositionsPageData(query.data?.positions ?? [], search, order, i18n.locale);
  const weights = new Map(
    valuations.flatMap(({ allocation }) => allocation.map(({ positionId, weightPercentage }) => [positionId, weightPercentage] as const))
  );
  const portfolios = [...new Map((all.data?.positions ?? []).map(({ portfolio }) => [portfolio.id, portfolio])).values()];

  const inlinePosition = inlineDetails
    ? inlineId === undefined
      ? positions[0]
      : positions.find((position) => position.id === inlineId)
    : undefined;
  const overlayPosition = inlineDetails ? undefined : positions.find((position) => position.id === overlayId);
  const hasActiveFilters = Boolean(search.trim() || portfolioId != null);

  function selectPosition(position: Position) {
    if (inlineDetails) {
      setOverlayId(undefined);
      setInlineId(inlinePosition?.id === position.id ? null : position.id);
    } else {
      setOverlayId(position.id);
    }
  }

  function selectPortfolio(id: string | null) {
    setPortfolioId(id);
    setOverlayId(undefined);
    if (inlineId !== null) setInlineId(undefined);
  }

  function clearFilters() {
    setSearch('');
    setPortfolioId(null);
    setOverlayId(undefined);
    if (inlineId !== null) setInlineId(undefined);
  }

  return {
    query,
    valuations,
    positions,
    weights,
    portfolios,
    search,
    setSearch,
    portfolioId,
    selectPortfolio,
    hasActiveFilters,
    clearFilters,
    order,
    setOrder,
    inlineDetails,
    inlinePosition,
    overlayPosition,
    selectPosition,
    closeInline: () => setInlineId(null),
    closeOverlay: () => setOverlayId(undefined)
  };
}

export type PositionsPageModel = ReturnType<typeof usePositionsPage>;
