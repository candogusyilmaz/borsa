import type { MessageDescriptor } from '@lingui/core';
import { Plural, Trans, useLingui } from '@lingui/react/macro';
import clsx from 'clsx';
import { getFinanceTone } from '~/shared/format/finance-tone';
import { useFormat } from '~/shared/format/use-format';
import type { PerformanceGrouping, PerformancePoint } from '../../hooks/use-dashboard-view';
import styles from './trade-performance-chart.module.css';

export interface PerformanceTooltipLabels {
  period: MessageDescriptor;
  cumulative: MessageDescriptor;
}

interface PerformanceTooltipProps {
  point: PerformancePoint;
  currency: string;
  grouping: PerformanceGrouping;
  labels: PerformanceTooltipLabels;
  className?: string;
}

export function PerformanceTooltip({ point, currency, grouping, labels, className }: PerformanceTooltipProps) {
  const { t } = useLingui();
  const format = useFormat();
  const date = format.date(point.date, { dateStyle: 'medium', timeZone: 'UTC' });
  const title = grouping === 'month' ? format.date(point.date, { month: 'long', year: 'numeric', timeZone: 'UTC' }) : t`Week of ${date}`;
  const hasPartialCoverage = point.coveredSaleCount < point.tradeCount;

  return (
    <output className={clsx(styles.tooltip, className)}>
      <time dateTime={new Date(point.date).toISOString()}>{title}</time>
      <span className={styles.tooltipRow}>
        <span>{t(labels.period)}</span>
        <strong data-tone={getFinanceTone(point.periodPnl ?? undefined)}>
          {point.periodPnl == null ? t`Unavailable` : format.currency(point.periodPnl, { currency, signDisplay: 'exceptZero' })}
        </strong>
      </span>
      <span className={styles.tooltipRow}>
        <span>{t(labels.cumulative)}</span>
        <strong data-tone={getFinanceTone(point.cumulative ?? undefined)}>
          {point.cumulative == null ? t`Unavailable` : format.currency(point.cumulative, { currency, signDisplay: 'exceptZero' })}
        </strong>
      </span>
      <small className={styles.tooltipCount}>
        <Plural
          value={point.tradeCount}
          one="# sale"
          other="# sales"
          comment="Count of sales with a recorded realized result in this chart period"
        />
        {hasPartialCoverage && (
          <>
            {' · '}
            <Trans comment="Coverage of realized sale projections in a chart bucket">
              {point.coveredSaleCount} of {point.tradeCount} sales covered
            </Trans>
          </>
        )}
      </small>
    </output>
  );
}
