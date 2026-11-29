import type { MessageDescriptor } from '@lingui/core';
import { Plural, useLingui } from '@lingui/react/macro';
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
  const title =
    grouping === 'month'
      ? format.date(point.date, { month: 'long', year: 'numeric', timeZone: 'UTC' })
      : grouping === 'week'
        ? t`Week of ${date}`
        : date;

  return (
    <output className={clsx(styles.tooltip, className)}>
      <time dateTime={new Date(point.date).toISOString()}>{title}</time>
      <span className={styles.tooltipRow}>
        <span>{t(labels.period)}</span>
        <strong data-tone={getFinanceTone(point.periodPnl ?? undefined)}>
          {point.periodPnl == null ? t`Unavailable` : format.toCurrency(point.periodPnl, false, currency)}
        </strong>
      </span>
      <span className={styles.tooltipRow}>
        <span>{t(labels.cumulative)}</span>
        <strong data-tone={getFinanceTone(point.cumulative ?? undefined)}>
          {point.cumulative == null ? t`Unavailable` : format.toCurrency(point.cumulative, false, currency)}
        </strong>
      </span>
      <small className={styles.tooltipCount}>
        <Plural
          value={point.tradeCount}
          one="# sale"
          other="# sales"
          comment="Count of sales with a recorded realized result in this chart period"
        />
      </small>
    </output>
  );
}
