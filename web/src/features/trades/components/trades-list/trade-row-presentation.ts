import { getFinanceTone } from '~/shared/format/finance-tone';
import type { useFormat } from '~/shared/format/use-format';
import type { TradeRow } from './use-trades-list';

type Formatter = ReturnType<typeof useFormat>;

export function formatTradeRow(trade: TradeRow, format: Formatter) {
  const { type, executedAt, position, quantity: units, price, grossAmount } = trade;
  const currency = position.currencyCode;
  const date = new Date(executedAt);
  const symbol = position.assetSymbol;
  const quantity = format.number(units, { maximumFractionDigits: 20 });
  const unitPrice = format.toCurrency(price, false, currency);
  const exactTotal = format.toCurrency(grossAmount, false, currency);
  const compactTotal = format.toCurrency(grossAmount, Math.abs(grossAmount) >= 1000, currency);
  const realizedProfit = type === 'SELL' ? trade.realizedProfit : undefined;
  const returnRate = type === 'SELL' ? trade.realizedReturnPercentage : undefined;
  const percentage = returnRate == null ? undefined : format.toLocalePercentage(returnRate, 2, { signDisplay: 'exceptZero' });
  const realized =
    realizedProfit == null
      ? undefined
      : format.currency(realizedProfit, {
          currency,
          notation: Math.abs(realizedProfit) >= 1000 ? 'compact' : 'standard',
          minimumFractionDigits: 2,
          maximumFractionDigits: 2,
          signDisplay: 'exceptZero'
        });

  return {
    type,
    executedAt,
    formattedDate: format.toFullDateTime(date),
    symbol,
    portfolioName: position.portfolio.name,
    quantity,
    unitPrice,
    exactTotal,
    compactTotal,
    hasDistinctExactTotal: type === 'BUY' && compactTotal !== exactTotal,
    realized,
    percentage,
    tone: getFinanceTone(realizedProfit ?? returnRate)
  };
}
