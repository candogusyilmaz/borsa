import { useLingui } from '@lingui/react/macro';
import { useState } from 'react';
import type { components } from '~/api/schema';
import { getFinanceTone } from '~/shared/format/finance-tone';
import { useFormat } from '~/shared/format/use-format';
import { useFxReferenceLabel } from '../../hooks/use-fx-reference-label';

export type DashboardView = components['schemas']['DashboardView'];

export function useDashboardSummary(dashboard: DashboardView) {
  const { t } = useLingui();
  const format = useFormat();
  const formatFxReference = useFxReferenceLabel();
  const [thisMonth, setThisMonth] = useState(false);
  const { reportingCurrency, valuation, profitByCurrency, sales } = dashboard;
  const partial = valuation.valuedPositionCount < valuation.openPositionCount;
  const hasOpenReturn = !partial && valuation.unrealizedProfit != null && valuation.openPositionCount > 0;

  const formatSigned = (amount: number, currency: string) => format.currency(amount, { currency, signDisplay: 'exceptZero' });
  const formatSignedPercent = (percentage: number) => format.toLocalePercentage(percentage, 2, { signDisplay: 'exceptZero' });

  const dailyChanges = profitByCurrency.flatMap(({ currencyCode, sessionPnl }) => {
    if (sessionPnl?.sessionProfit == null) return [];
    const change = sessionPnl.sessionProfit;
    return [
      {
        currencyCode,
        tone: getFinanceTone(change),
        formattedChange: formatSigned(change, currencyCode),
        formattedPercent:
          sessionPnl.capitalCommittedReturnPercentage != null
            ? formatSignedPercent(sessionPnl.capitalCommittedReturnPercentage)
            : undefined,
        sessionDate: sessionPnl.window?.sessionDate,
        formattedDate: sessionPnl.window?.sessionDate
          ? format.date(new Date(sessionPnl.window.sessionDate), { day: 'numeric', month: 'short', timeZone: 'UTC' })
          : undefined
      }
    ];
  });

  const realizedEntries = profitByCurrency.map(({ currencyCode, lifetimeRealized, currentMonthRealized }) => {
    const amount = thisMonth ? currentMonthRealized : lifetimeRealized;
    return {
      currencyCode,
      tone: getFinanceTone(amount.profit),
      formattedProfit: amount.profit == null ? null : formatSigned(amount.profit, currencyCode),
      coveredSaleCount: amount.coveredSaleCount,
      saleCount: amount.saleCount,
      hasPartialCoverage: amount.coveredSaleCount !== amount.saleCount
    };
  });

  const periodAction = thisMonth
    ? t({ comment: 'Toggle from this month’s realized result to all time', message: 'This month · see all time' })
    : t({ comment: 'Toggle from the all-time realized result to this month', message: 'All time · see this month' });

  return {
    reportingCurrency,
    partial,
    balanceHeadline:
      partial && valuation.valuedPositionCount > 0
        ? t`Priced subtotal`
        : t({ comment: 'Dashboard headline for the total value of open investments', message: 'Total balance' }),
    formattedBalance: valuation.pricedMarketValue == null ? null : format.toCurrency(valuation.pricedMarketValue, false, reportingCurrency),
    valuedPositionCount: valuation.valuedPositionCount,
    openPositionCount: valuation.openPositionCount,
    hasOpenReturn,
    openReturnTone: getFinanceTone(valuation.unrealizedProfit ?? undefined),
    formattedOpenReturn: valuation.unrealizedProfit == null ? null : formatSigned(valuation.unrealizedProfit, reportingCurrency),
    formattedOpenReturnPercent:
      valuation.unrealizedReturnPercentage == null ? null : formatSignedPercent(valuation.unrealizedReturnPercentage),
    fxReference: formatFxReference(valuation),
    dailyChanges,
    thisMonth,
    togglePeriod: () => setThisMonth((current) => !current),
    periodAction,
    realizedEntries,
    showRealizedCurrencyCode: profitByCurrency.length > 1,
    zeroRealized: format.toCurrency(0, false, reportingCurrency),
    winRate: {
      formatted: sales.winRatePercentage == null ? null : format.toLocalePercentage(sales.winRatePercentage, 2),
      saleCount: sales.saleCount,
      profitableSaleCount: sales.profitableSaleCount,
      coveredSaleCount: sales.coveredSaleCount,
      hasPartialCoverage: sales.coveredSaleCount !== sales.saleCount
    }
  };
}

export type DashboardSummaryModel = ReturnType<typeof useDashboardSummary>;
