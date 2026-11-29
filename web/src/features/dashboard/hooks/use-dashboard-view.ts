import { useState } from 'react';
import { $api } from '~/api/openapi';
import { useFormat } from '~/shared/format/use-format';
import { isMobileViewport } from '~/shared/hooks/use-is-mobile';

export type ChartRange = 'THREE_MONTHS' | 'SIX_MONTHS' | 'ALL';
export type PerformanceGrouping = 'week' | 'month';
export type PerformancePoint = {
  date: number;
  periodPnl: number | null;
  cumulative: number | null;
  tradeCount: number;
  coveredSaleCount: number;
  tickLabel: string;
};

export function useDashboardView() {
  const { data: dashboards } = $api.useSuspenseQuery('get', '/api/dashboards');
  const [selectedId, setSelectedId] = useState<string>();
  const [range, setChartRange] = useState<ChartRange>(() => (isMobileViewport() ? 'ALL' : 'SIX_MONTHS'));
  const [selectedCurrency, setCurrency] = useState<string>();
  const format = useFormat();
  const selected = dashboards.find(({ id }) => id === selectedId) ?? dashboards.find(({ isDefault }) => isDefault) ?? dashboards[0];
  const params = { path: { dashboardId: selected?.id ?? '' } };
  const dashboard = $api.useQuery('get', '/api/dashboards/{dashboardId}', { params }, { enabled: !!selected?.id });
  const currencies = dashboard.data?.profitByCurrency.map(({ currencyCode }) => currencyCode) ?? [];
  const defaultCurrency = dashboard.data?.reportingCurrency;
  const currency = currencies.includes(selectedCurrency ?? '')
    ? selectedCurrency
    : defaultCurrency && currencies.includes(defaultCurrency)
      ? defaultCurrency
      : (currencies[0] ?? defaultCurrency);
  const periodicGrouping: PerformanceGrouping = range === 'THREE_MONTHS' ? 'week' : 'month';
  const series = $api.useQuery(
    'get',
    '/api/dashboards/{dashboardId}/realized-profit',
    {
      params: { ...params, query: { range, grouping: periodicGrouping === 'week' ? 'WEEK' : 'MONTH', currency: currency ?? '' } }
    },
    { enabled: !!selected?.id && !!currency }
  );
  const points: PerformancePoint[] = (series.data?.points ?? []).map(
    ({ startDate, profit, cumulativeProfit, saleCount, coveredSaleCount }) => {
      const date = Date.parse(startDate);
      return {
        date,
        periodPnl: profit ?? null,
        cumulative: cumulativeProfit ?? null,
        tradeCount: saleCount ?? 0,
        coveredSaleCount: coveredSaleCount ?? 0,
        tickLabel: format.date(date, {
          timeZone: 'UTC',
          month: 'short',
          ...(periodicGrouping === 'week' ? { day: 'numeric' } : { year: '2-digit' })
        })
      };
    }
  );

  return {
    dashboards,
    selected,
    setSelectedId,
    dashboard,
    series,
    points,
    range,
    setChartRange,
    periodicGrouping,
    currencies,
    currency,
    setCurrency
  };
}

export type DashboardModel = ReturnType<typeof useDashboardView>;
