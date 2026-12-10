import { Plural, Trans, useLingui } from '@lingui/react/macro';
import { Button, SegmentedControl, Select, Skeleton } from '@mantine/core';
import { type KeyboardEvent, useRef } from 'react';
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
  const barRefs = useRef<(HTMLButtonElement | null)[]>([]);
  const { period, monthly, currencies, currency, reportStatus, trades, series, bars, span, baseline, active, yearLabel, weekLabel } = model;

  if (reportStatus?.isPending) {
    return (
      <output className={styles.loadingState} aria-label={t`Loading earnings`}>
        <Skeleton h={150} />
      </output>
    );
  }
  if (reportStatus?.isError) {
    return (
      <InlineState
        className={styles.state}
        error
        action={
          <Button variant="default" loading={reportStatus.isFetching} onClick={() => void reportStatus.refetch()}>
            <Trans>Try again</Trans>
          </Button>
        }>
        <Trans>Could not load earnings.</Trans>
      </InlineState>
    );
  }
  if (!currency) {
    return (
      <InlineState className={styles.state}>
        <Trans>No realized sales in this period.</Trans>
      </InlineState>
    );
  }

  const money = (value: number) => format.currency(value, { currency, signDisplay: 'exceptZero' });
  const total = series?.total.profit;
  const count = series?.total.saleCount ?? 0;

  function handleBarKeyDown(event: KeyboardEvent<HTMLButtonElement>, index: number) {
    if (bars.length === 0) return;
    let nextIndex: number | undefined;
    if (event.key === 'ArrowRight') nextIndex = (index + 1) % bars.length;
    else if (event.key === 'ArrowLeft') nextIndex = (index - 1 + bars.length) % bars.length;
    else if (event.key === 'Home') nextIndex = 0;
    else if (event.key === 'End') nextIndex = bars.length - 1;
    if (nextIndex == null) return;
    event.preventDefault();
    model.selectBar(nextIndex);
    barRefs.current[nextIndex]?.focus();
  }

  return (
    <div className={styles.view}>
      <div className={styles.header}>
        <div className={styles.summary}>
          <span>
            <Trans>Realized P&L</Trans>
          </span>
          {trades.isPending ? (
            <Skeleton h={28} w={110} />
          ) : (
            <FinanceBadge as="strong" variant="text" tone={getFinanceTone(total)}>
              {total == null ? t`Unavailable` : money(total)}
            </FinanceBadge>
          )}
          {series && series.total.coveredSaleCount !== count && (
            <small>
              <Trans comment="Number of available realized sale projections">
                {series.total.coveredSaleCount} of {count} sales covered
              </Trans>
            </small>
          )}
        </div>
        <div className={styles.controls}>
          <PeriodNavigator
            label={series ? (monthly ? yearLabel : weekLabel) : '—'}
            onPrev={() => model.navigate(series?.previousAnchor ?? undefined)}
            onNext={() => model.navigate(series?.nextAnchor ?? undefined)}
            canPrev={!trades.isPending && !!series?.previousAnchor}
            canNext={!trades.isPending && !!series?.nextAnchor}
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
              size="xs"
              value={currency}
              data={currencies}
              allowDeselect={false}
              onChange={model.changeCurrency}
              className={styles.currency}
            />
          )}
        </div>
      </div>
      {trades.isPending ? (
        <output className={styles.loadingState} aria-label={t`Loading earnings`}>
          <Skeleton h={150} radius="md" />
        </output>
      ) : trades.isError ? (
        <InlineState
          className={styles.state}
          error
          action={
            <Button variant="default" loading={trades.isFetching} onClick={() => void trades.refetch()}>
              <Trans>Try again</Trans>
            </Button>
          }>
          <Trans>Could not load earnings.</Trans>
        </InlineState>
      ) : series && count > 0 ? (
        <div className={styles.canvas}>
          <fieldset className={styles.chart} data-monthly={monthly || undefined} aria-label={t`Realized profit and loss by period`}>
            {bars.map(({ index, label, fullLabel, profit, saleCount }) => {
              const unavailable = profit == null && saleCount > 0;
              return (
                <button
                  ref={(node) => {
                    barRefs.current[index] = node;
                  }}
                  type="button"
                  key={index}
                  className={styles.column}
                  aria-label={`${fullLabel}, ${profit == null ? t`Unavailable` : money(profit)}`}
                  aria-pressed={index === active?.index}
                  onKeyDown={(event) => handleBarKeyDown(event, index)}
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
                      data-unavailable={unavailable || undefined}
                      style={{
                        blockSize: profit ? `${(Math.abs(profit) / span) * 92}%` : unavailable ? '10px' : '2px',
                        ...(profit != null && profit < 0 ? { insetBlockStart: `${100 - baseline}%` } : { insetBlockEnd: `${baseline}%` })
                      }}
                    />
                  </span>
                  <span className={styles.label}>{label}</span>
                </button>
              );
            })}
          </fieldset>
          {active && (
            <p className={styles.detail}>
              <span>
                {active.fullLabel}
                {active.saleCount > 0 && (
                  <>
                    {' · '}
                    <Plural
                      value={active.saleCount}
                      one="# sale"
                      other="# sales"
                      comment="Count of sales with a recorded realized result in this chart period"
                    />
                  </>
                )}
                {active.coveredSaleCount < active.saleCount && (
                  <>
                    {' · '}
                    <Trans comment="Coverage of realized sale projections in a chart bucket">
                      {active.coveredSaleCount} of {active.saleCount} sales covered
                    </Trans>
                  </>
                )}
              </span>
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
