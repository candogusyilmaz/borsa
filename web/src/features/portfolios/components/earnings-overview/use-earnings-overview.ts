import { useState } from 'react';
import { $api } from '~/api/openapi';
import type { components } from '~/api/schema';
import { useFormat } from '~/shared/format/use-format';

type Period = 'monthly' | 'weekly';

export interface ReportStatus {
  isPending: boolean;
  isError: boolean;
  isFetching?: boolean;
  refetch: () => unknown;
}

export function useEarningsOverview(portfolioId: string, profit: components['schemas']['NativeProfit'][], reportStatus?: ReportStatus) {
  const format = useFormat();
  const [period, setPeriod] = useState<Period>('monthly');
  const [anchor, setAnchor] = useState<string>();
  const [selectedCurrency, selectCurrency] = useState<string>();
  const [selectedBar, selectBar] = useState<number>();
  const currencies = profit.map(({ currencyCode }) => currencyCode);
  const currency = currencies.includes(selectedCurrency ?? '') ? selectedCurrency : currencies[0];
  const monthly = period === 'monthly';
  const trades = $api.useQuery(
    'get',
    '/api/portfolios/{portfolioId}/realized-profit',
    {
      params: { path: { portfolioId }, query: { currency: currency ?? '', range: monthly ? 'YEAR' : 'WEEK', anchor } }
    },
    { enabled: !!currency }
  );

  const series = trades.data;
  const bars = (series?.points ?? []).map(({ startDate, profit: pointProfit, saleCount, coveredSaleCount }, index) => ({
    index,
    label: format.date(new Date(startDate), { timeZone: 'UTC', ...(monthly ? { month: 'short' } : { weekday: 'short' }) }),
    fullLabel: format.date(new Date(startDate), {
      timeZone: 'UTC',
      ...(monthly ? { month: 'long', year: 'numeric' } : { dateStyle: 'long' })
    }),
    profit: pointProfit,
    saleCount,
    coveredSaleCount: coveredSaleCount ?? saleCount
  }));
  const numeric = bars.flatMap(({ profit: pointProfit }) => (pointProfit == null ? [] : [pointProfit]));
  const high = Math.max(0, ...numeric);
  const low = Math.min(0, ...numeric);
  const span = high - low;
  const baseline = span > 0 ? 4 + (-low / span) * 92 : 50;
  const active = bars[selectedBar ?? Math.max(0, ...bars.filter(({ saleCount }) => saleCount > 0).map(({ index }) => index))];
  const yearLabel = series ? format.date(new Date(series.from), { year: 'numeric', timeZone: 'UTC' }) : '';
  const weekLabel = series
    ? format.dateRange(new Date(series.from), new Date(new Date(series.to).getTime() - 86_400_000), {
        month: 'short',
        day: 'numeric',
        year: 'numeric',
        timeZone: 'UTC'
      })
    : '';

  function navigate(next: string | undefined) {
    setAnchor(next);
    selectBar(undefined);
  }

  function changePeriod(next: Period) {
    setPeriod(next);
    navigate(undefined);
  }

  function changeCurrency(next: string | null) {
    if (next) selectCurrency(next);
    selectBar(undefined);
  }

  return {
    period,
    monthly,
    currencies,
    currency,
    reportStatus,
    trades,
    series,
    bars,
    span,
    baseline,
    active,
    yearLabel,
    weekLabel,
    selectBar,
    navigate,
    changePeriod,
    changeCurrency
  };
}

export type EarningsOverviewModel = ReturnType<typeof useEarningsOverview>;
