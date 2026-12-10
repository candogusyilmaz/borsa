import { useLingui } from '@lingui/react/macro';
import { useState } from 'react';
import type { components } from '~/api/schema';
import { getCollator } from '~/shared/format/format';
import { normalizeSearchText } from '~/shared/utils/search';
import { usePositions } from './use-positions';

export type Position = components['schemas']['PositionResponse'];
const pageSize = 10;

export function usePositionsView(portfolioId: string | undefined, onOpenPosition?: (position: Position) => void) {
  const { i18n } = useLingui();
  const query = usePositions(portfolioId);
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(1);
  const [selectedId, setSelectedId] = useState<string>();
  const allPositions = query.data?.positions ?? [];
  const term = normalizeSearchText(search.trim());
  const collator = getCollator(i18n.locale);
  const filtered = allPositions
    .filter(
      ({ asset, portfolio }) =>
        !term || [asset.symbol, asset.name, portfolio.name].some((value) => normalizeSearchText(value).includes(term))
    )
    .sort((a, b) => collator.compare(a.asset.symbol, b.asset.symbol));
  const pages = Math.ceil(filtered.length / pageSize);
  const currentPage = Math.max(1, Math.min(page, pages));

  return {
    query,
    search,
    pages,
    currentPage,
    setPage,
    filteredCount: filtered.length,
    hasMultiplePortfolios: new Set(allPositions.map(({ portfolio }) => portfolio.id)).size > 1,
    positions: filtered.slice((currentPage - 1) * pageSize, currentPage * pageSize),
    selected: allPositions.find((position) => position.id === selectedId),
    select: onOpenPosition ?? ((position: Position) => setSelectedId(position.id)),
    close: () => setSelectedId(undefined),
    updateSearch(value: string) {
      setSearch(value);
      setPage(1);
    }
  };
}

export type PositionsModel = ReturnType<typeof usePositionsView>;
