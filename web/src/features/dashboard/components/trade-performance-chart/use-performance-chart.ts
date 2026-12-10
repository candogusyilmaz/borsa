import { useLingui } from '@lingui/react/macro';
import { useState } from 'react';
import { getFinanceTone } from '~/shared/format/finance-tone';
import { useFormat } from '~/shared/format/use-format';
import type { ChartRange, DashboardModel } from '../../hooks/use-dashboard-view';

export type ChartMode = 'cumulative' | 'periodic';

export function usePerformanceChart(model: DashboardModel, currency: string) {
  const { t } = useLingui();
  const format = useFormat();
  const [mode, setMode] = useState<ChartMode>('cumulative');
  const [showBars, setShowBars] = useState(true);
  const { series: trades, range, points, periodicGrouping: grouping } = model;
  const total = trades.data?.total;
  const count = total?.saleCount ?? 0;
  const coveredSaleCount = total?.coveredSaleCount ?? count;

  return {
    trades,
    range,
    setRange: model.setChartRange,
    points,
    grouping,
    currency,
    currencies: model.currencies,
    setCurrency: model.setCurrency,
    mode,
    setMode,
    showBars,
    toggleBars: () => setShowBars((current) => !current),
    count,
    coveredSaleCount,
    hasPartialCoverage: total != null && coveredSaleCount !== count,
    cumulativeFormatted: total?.profit == null ? null : format.currency(total.profit, { currency, signDisplay: 'exceptZero' }),
    totalTone: getFinanceTone(total?.profit ?? undefined),
    rangeLabel: range === 'ALL' ? t`Cumulative total` : range === 'SIX_MONTHS' ? t`Last 6 months` : t`Last 3 months`,
    rangeOptions: [
      { value: 'THREE_MONTHS', label: t({ message: '3M', comment: 'Compact chart filter for the last three months' }) },
      { value: 'SIX_MONTHS', label: t({ message: '6M', comment: 'Compact chart filter for the last six months' }) },
      { value: 'ALL', label: t`All` }
    ] as { value: ChartRange; label: string }[],
    modeOptions: [
      { value: 'cumulative', label: t`Cumulative` },
      { value: 'periodic', label: grouping === 'month' ? t`Monthly` : t`Weekly` }
    ] as { value: ChartMode; label: string }[]
  };
}

export type PerformanceChartModel = ReturnType<typeof usePerformanceChart>;
