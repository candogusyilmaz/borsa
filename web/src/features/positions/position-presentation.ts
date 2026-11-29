export function getPositionCurrencyOptions(currency: string, _market?: boolean): Intl.NumberFormatOptions {
  return { currency };
}

export interface PositionAllocation {
  weight: number;
  colorIndex: number;
}

export interface PositionHighlight {
  id?: string;
  onHover: (id?: string) => void;
  onFocus: (id?: string) => void;
}

export function getPositionHighlightProps(id: string, highlight?: PositionHighlight) {
  if (!highlight) return {};
  return {
    'data-highlighted': highlight.id === id || undefined,
    onMouseEnter: () => highlight.onHover(id),
    onMouseLeave: () => highlight.onHover(undefined),
    onFocus: () => highlight.onFocus(id),
    onBlur: () => highlight.onFocus(undefined)
  };
}

const DEFAULT_MAX_DATA_AGE_SECONDS = 15 * 60 * 60;

export function isDataStale(lastUpdatedTimestamp: Date | string | undefined) {
  if (!lastUpdatedTimestamp) return false;
  return Date.now() - new Date(lastUpdatedTimestamp).getTime() > DEFAULT_MAX_DATA_AGE_SECONDS * 1000;
}
