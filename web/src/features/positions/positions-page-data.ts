import { msg } from '@lingui/core/macro';
import { getCollator } from '~/shared/format/format';
import type { Position } from './hooks/use-positions-view';

export type PositionOrder = 'value' | 'symbol' | 'profit' | 'return-high' | 'return-low';

export const POSITION_SORT_OPTIONS = [
  { value: 'value', label: msg({ message: 'Highest value', comment: 'Sort by current market value, largest holding first' }) },
  { value: 'symbol', label: msg({ message: 'Alphabetical (A–Z)', comment: 'Sort positions by ticker symbol' }) },
  { value: 'profit', label: msg({ message: 'Highest profit', comment: 'Sort by unrealized profit amount in the position currency' }) },
  { value: 'return-high', label: msg({ message: 'Highest return (%)', comment: 'Sort by unrealized percentage return, largest first' }) },
  { value: 'return-low', label: msg({ message: 'Lowest return (%)', comment: 'Sort by unrealized percentage return, smallest first' }) }
] as const;

function searchable(value: string) {
  return value
    .toLowerCase()
    .normalize('NFD')
    .replace(/\p{Diacritic}/gu, '')
    .replace(/\u0131/g, 'i');
}

function compareNumbers(a: number | null | undefined, b: number | null | undefined, direction: number) {
  if (a == null) return b == null ? 0 : 1;
  if (b == null) return -1;
  return (a - b) * direction;
}

export function getPositionsPageData(positions: Position[], search: string, order: PositionOrder, locale: string) {
  const term = searchable(search.trim());
  const collator = getCollator(locale);
  return positions
    .filter(({ asset, portfolio }) => !term || [asset.symbol, asset.name, portfolio.name].some((item) => searchable(item).includes(term)))
    .sort((a, b) => {
      let byMetric = 0;
      switch (order) {
        case 'value':
        case 'profit': {
          const field = order === 'value' ? 'marketValue' : 'unrealizedProfit';
          byMetric = collator.compare(a.currencyCode, b.currencyCode) || compareNumbers(a[field], b[field], -1);
          break;
        }
        case 'return-high':
        case 'return-low':
          byMetric = compareNumbers(a.unrealizedReturnPercentage, b.unrealizedReturnPercentage, order === 'return-high' ? -1 : 1);
          break;
      }
      return byMetric || collator.compare(a.asset.symbol, b.asset.symbol) || collator.compare(a.portfolio.name, b.portfolio.name);
    });
}
