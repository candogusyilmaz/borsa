import { Trans, useLingui } from '@lingui/react/macro';
import { Button, SegmentedControl, Select, Skeleton } from '@mantine/core';
import { useState } from 'react';
import { $api } from '~/api/openapi';
import type { components } from '~/api/schema';
import { FinanceBadge } from '~/shared/components/finance-badge/finance-badge';
import { InlineState } from '~/shared/components/inline-state/inline-state';
import { getFinanceTone } from '~/shared/format/finance-tone';
import { useFormat } from '~/shared/format/use-format';
import styles from './earnings-overview.module.css';
import { PeriodNavigator } from './period-navigator';

type Period = 'monthly' | 'weekly';

export function EarningsOverview({ portfolioId, profit }: { portfolioId: string; profit: components['schemas']['NativeProfit'][] }) {
  const { t } = useLingui();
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
  if (!currency)
    return (
      <InlineState className={styles.state}>
        <Trans>No realized sales in this period.</Trans>
      </InlineState>
    );
  if (trades.isPending) return <Skeleton h={150} aria-label={t`Loading earnings`} />;
  if (trades.isError)
    return (
      <InlineState
        className={styles.state}
        error
        action={
          <Button variant="default" onClick={() => void trades.refetch()}>
            <Trans>Try again</Trans>
          </Button>
        }>
        <Trans>Could not load earnings.</Trans>
      </InlineState>
    );

  if (!trades.data) return null;
  const series = trades.data;
  const bars = series.points.map(({ startDate, profit, saleCount }, index) => ({
    index,
    label: format.date(new Date(startDate), { timeZone: 'UTC', ...(monthly ? { month: 'short' } : { weekday: 'short' }) }),
    fullLabel: format.date(new Date(startDate), {
      timeZone: 'UTC',
      ...(monthly ? { month: 'long', year: 'numeric' } : { dateStyle: 'long' })
    }),
    profit,
    saleCount
  }));
  const numeric = bars.flatMap(({ profit }) => (profit == null ? [] : [profit]));
  const high = Math.max(0, ...numeric);
  const low = Math.min(0, ...numeric);
  const span = high - low;
  const baseline = span > 0 ? 4 + (-low / span) * 92 : 50;
  const active = bars[selectedBar ?? Math.max(0, ...bars.filter(({ saleCount }) => saleCount > 0).map(({ index }) => index))];
  const weekLabel = format.dateRange(new Date(series.from), new Date(new Date(series.to).getTime() - 86_400_000), {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
    timeZone: 'UTC'
  });
  const money = (value: number) => format.currency(value, { currency, signDisplay: 'exceptZero' });
  const total = series.total.profit;
  const count = series.total.saleCount;

  function navigate(next: string | undefined) {
    setAnchor(next);
    selectBar(undefined);
  }

  return (
    <div className={styles.view}>
      <div className={styles.header}>
        <div className={styles.summary}>
          <span>
            <Trans>Realized P&L</Trans>
          </span>
          <FinanceBadge as="strong" variant="text" tone={getFinanceTone(total)}>
            {total == null ? t`Unavailable` : money(total)}
          </FinanceBadge>
          {series.total.coveredSaleCount !== count && (
            <small>
              <Trans comment="Number of available realized sale projections">
                {series.total.coveredSaleCount} of {count} sales covered
              </Trans>
            </small>
          )}
        </div>
        <div className={styles.controls}>
          <PeriodNavigator
            label={monthly ? series.from.slice(0, 4) : weekLabel}
            onPrev={() => navigate(series.previousAnchor ?? undefined)}
            onNext={() => navigate(series.nextAnchor ?? undefined)}
            canPrev={!!series.previousAnchor}
            canNext={!!series.nextAnchor}
          />
          <SegmentedControl
            aria-label={t`Earnings period`}
            size="xs"
            value={period}
            onChange={(value) => {
              setPeriod(value === 'weekly' ? 'weekly' : 'monthly');
              navigate(undefined);
            }}
            data={[
              { label: t`Weekly`, value: 'weekly' },
              { label: t`Monthly`, value: 'monthly' }
            ]}
          />
          {currencies.length > 1 && (
            <Select
              aria-label={t`Earnings currency`}
              value={currency}
              data={currencies}
              allowDeselect={false}
              onChange={(value) => {
                if (value) selectCurrency(value);
                selectBar(undefined);
              }}
              className={styles.currency}
            />
          )}
        </div>
      </div>
      {count > 0 ? (
        <div className={styles.canvas}>
          <fieldset className={styles.chart} data-monthly={monthly || undefined} aria-label={t`Realized profit and loss by period`}>
            {bars.map(({ index, label, fullLabel, profit }) => (
              <button
                type="button"
                key={index}
                className={styles.column}
                aria-label={`${fullLabel}, ${profit == null ? t`Unavailable` : money(profit)}`}
                aria-pressed={index === active?.index}
                onPointerEnter={(event) => {
                  if (event.pointerType === 'mouse') selectBar(index);
                }}
                onFocus={() => selectBar(index)}
                onClick={() => selectBar(index)}>
                <span className={styles.plot}>
                  <span aria-hidden="true" className={styles.zero} style={{ insetBlockEnd: `${baseline}%` }} />
                  <span
                    aria-hidden="true"
                    className={styles.bar}
                    data-tone={getFinanceTone(profit ?? undefined)}
                    style={{
                      blockSize: profit ? `${(Math.abs(profit) / span) * 92}%` : '2px',
                      ...(profit != null && profit < 0 ? { insetBlockStart: `${100 - baseline}%` } : { insetBlockEnd: `${baseline}%` })
                    }}
                  />
                </span>
                <span className={styles.label}>{label}</span>
              </button>
            ))}
          </fieldset>
          {active && (
            <p className={styles.detail}>
              <span>{active.fullLabel}</span>
              <FinanceBadge variant="text" tone={getFinanceTone(active.profit)}>
                {active.profit == null ? t`Unavailable` : money(active.profit)}
              </FinanceBadge>
            </p>
          )}
        </div>
      ) : (
        <InlineState className={styles.state}>
          <Trans>No realized P&L in this period.</Trans>
        </InlineState>
      )}
    </div>
  );
}
