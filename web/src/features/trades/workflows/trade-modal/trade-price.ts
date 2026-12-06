type PriceSelection = { id: string; currencyCode: string; lastPrice?: number | null };
type TradePrice = { assetId: string; currencyCode: string; value: string; edited: boolean };

function matchesSelection(selection: PriceSelection, current: TradePrice | undefined): current is TradePrice {
  return current?.assetId === selection.id && current.currencyCode === selection.currencyCode;
}

export function updateTradePrice(selection: PriceSelection | undefined, current: TradePrice | undefined): TradePrice | undefined {
  if (!selection) return undefined;
  if (matchesSelection(selection, current) && (current.edited || current.value || !selection.lastPrice)) return current;

  const price = selection.lastPrice;
  const value = price
    ? new Intl.NumberFormat('en-US', {
        useGrouping: false,
        minimumFractionDigits: 2,
        maximumFractionDigits: price < 1 ? 8 : 6
      }).format(price)
    : '';
  return { assetId: selection.id, currencyCode: selection.currencyCode, value, edited: false };
}

export function enterTradePrice(selection: PriceSelection, value: string): TradePrice {
  return { assetId: selection.id, currencyCode: selection.currencyCode, value, edited: true };
}

export function executionDecimal(value: string) {
  const normalized = value
    .replace(/^0+(?=\d)/, '')
    .replace(/^\./, '0.')
    .replace(/\.$/, '');
  if (!/^\d{1,20}(?:\.\d{1,18})?$/.test(normalized) || !/[1-9]/.test(normalized)) return null;
  return normalized;
}

export function executionPrice(selection: PriceSelection | undefined, current: TradePrice | undefined) {
  if (!selection || !matchesSelection(selection, current)) return null;
  const price = executionDecimal(current.value);
  return price == null ? null : { assetId: current.assetId, currencyCode: current.currencyCode, price };
}
