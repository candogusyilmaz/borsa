import { Trans, useLingui } from '@lingui/react/macro';
import { Button, SegmentedControl, Select, Skeleton } from '@mantine/core';
import type { components } from '~/api/schema';
import { FinanceBadge } from '~/shared/components/finance-badge/finance-badge';
import { InlineState } from '~/shared/components/inline-state/inline-state';
import { getFinanceTone } from '~/shared/format/finance-tone';
import { useFormat } from '~/shared/format/use-format';
import styles from './earnings-overview.module.css';
import { PeriodNavigator } from './period-navigator';
import { type EarningsOverviewModel, useEarningsOverview } from './use-earnings-overview';

interface EarningsOverviewProps {
  portfolioId: string;
  profit: components['schemas']['NativeProfit'][];
  model?: EarningsOverviewModel;
}

export function EarningsOverview(props: EarningsOverviewProps) {
  if (props.model) return <EarningsOverviewContent model={props.model} />;
  return <ManagedEarningsOverview portfolioId={props.portfolioId} profit={props.profit} />;
}

function ManagedEarningsOverview({ portfolioId, profit }: Omit<EarningsOverviewProps, 'model'>) {
  const model = useEarningsOverview(portfolioId, profit);
  return <EarningsOverviewContent model={model} />;
}

function EarningsOverviewContent({ model }: { model: EarningsOverviewModel }) {
  const { t } = useLingui();
  const format = useFormat();
  const { period, monthly, currencies, currency, trades, series, bars, span, baseline, active, weekLabel } = model;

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

  if (!series) return null;
  const money = (value: number) => format.currency(value, { currency, signDisplay: 'exceptZero' });
  const total = series.total.profit;
  const count = series.total.saleCount;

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
            onPrev={() => model.navigate(series.previousAnchor ?? undefined)}
            onNext={() => model.navigate(series.nextAnchor ?? undefined)}
            canPrev={!!series.previousAnchor}
            canNext={!!series.nextAnchor}
          />
          <SegmentedControl
            aria-label={t`Earnings period`}
            size="xs"
            value={period}
            onChange={(value) => model.changePeriod(value === 'weekly' ? 'weekly' : 'monthly')}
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
              onChange={model.changeCurrency}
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
                  if (event.pointerType === 'mouse') model.selectBar(index);
                }}
                onFocus={() => model.selectBar(index)}
                onClick={() => model.selectBar(index)}>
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
