import { msg } from '@lingui/core/macro';
import { Plural, Trans, useLingui } from '@lingui/react/macro';
import { Button, SegmentedControl, Select, Skeleton } from '@mantine/core';
import clsx from 'clsx';
import { InlineState } from '~/shared/components/inline-state/inline-state';
import type { ChartRange } from '../../hooks/use-dashboard-view';
import { PerformancePlot, type PerformancePlotConfig } from './performance-plot';
import mobileStyles from './trade-performance-chart.mobile.module.css';
import styles from './trade-performance-chart.module.css';
import type { PerformanceChartModel } from './use-performance-chart';

const MOBILE_PLOT_CONFIG: PerformancePlotConfig = {
  colorScheme: 'semantic',
  overlayBarsOnCumulative: true,
  tooltipTrigger: 'click',
  dismissTooltipOnOutsideClick: true,
  margin: { top: 8, right: 4, bottom: 0, left: 0 },
  xAxisScale: 'auto',
  xAxisMinTickGap: 14,
  xAxisPadding: { left: 4, right: 8 },
  xAxisFontSize: 10,
  yAxisFontSize: 10,
  yAxisIncludeHidden: true,
  maxBarSize: 14,
  barFillOpacity: 0.34,
  chartClassName: mobileStyles.chart,
  tooltipClassName: mobileStyles.tooltip,
  tooltipLabels: {
    period: msg({ comment: 'Realized gain or loss in the selected chart bucket', message: 'Period result' }),
    cumulative: msg({ comment: 'Running total of realized gains and losses through the selected chart bucket', message: 'Total so far' })
  }
};

export function TradePerformanceChartMobile({ chart }: { chart: PerformanceChartModel }) {
  const { t } = useLingui();
  const { count } = chart;

  return (
    <section className={clsx(styles.performance, mobileStyles.performance)} aria-labelledby="performance-title">
      <div className={clsx(styles.chartHeader, mobileStyles.chartHeader)}>
        <div className={styles.sectionTitle}>
          <div className={clsx(styles.chartTitle, mobileStyles.chartTitle)}>
            <h2 id="performance-title">
              <Trans>Realized profit chart</Trans>
            </h2>
            {chart.trades.isSuccess && (
              <span>
                ·{' '}
                <Plural
                  value={count}
                  one="# sale"
                  other="# sales"
                  comment="Count of sales with a recorded realized result in this chart period"
                />
              </span>
            )}
          </div>
          {chart.trades.isSuccess && count > 0 && (
            <output className={styles.chartSummary}>
              <strong className={clsx(styles.chartTotal, mobileStyles.chartTotal)} data-tone={chart.totalTone}>
                {chart.cumulativeFormatted ?? (
                  <span role="img" aria-label={t`Unavailable`}>
                    —
                  </span>
                )}
              </strong>
              {chart.rangeLabel}
              {chart.hasPartialCoverage && (
                <span>
                  <Trans comment="Coverage of realized sale projections in the chart">
                    {chart.coveredSaleCount} of {count} sales covered
                  </Trans>
                </span>
              )}
            </output>
          )}
        </div>
        <div className={clsx(styles.chartControls, mobileStyles.chartControls)}>
          <button className={mobileStyles.barsToggle} type="button" aria-pressed={chart.showBars} onClick={chart.toggleBars}>
            <Trans comment="Toggles the period profit/loss bars over the dashboard’s running total line">Bars</Trans>
          </button>
          <SegmentedControl<ChartRange>
            size="xs"
            className={styles.chartRange}
            aria-label={t`Performance period`}
            value={chart.range}
            onChange={chart.setRange}
            data={chart.rangeOptions}
          />
          {chart.currencies.length > 1 && (
            <Select
              size="xs"
              className={styles.chartCurrency}
              aria-label={t`Realized P&L currency`}
              value={chart.currency}
              data={chart.currencies}
              allowDeselect={false}
              onChange={(selected) => chart.setCurrency(selected ?? undefined)}
            />
          )}
        </div>
      </div>
      <div className={clsx(styles.chartSurface, mobileStyles.chartSurface)}>
        {chart.trades.isPending && (
          <output className={styles.loadingState} aria-label={t`Loading performance chart`}>
            <Skeleton className={clsx(styles.chart, mobileStyles.chart)} />
          </output>
        )}
        {chart.trades.isError && (
          <InlineState
            className={styles.state}
            error
            action={
              <Button variant="default" loading={chart.trades.isFetching} onClick={() => void chart.trades.refetch()}>
                <Trans>Try again</Trans>
              </Button>
            }>
            <Trans>Could not load realized performance.</Trans>
          </InlineState>
        )}
        {chart.trades.isSuccess &&
          (chart.count > 0 ? (
            <PerformancePlot
              points={chart.points}
              currency={chart.currency}
              mode="cumulative"
              grouping={chart.grouping}
              showBars={chart.showBars}
              config={MOBILE_PLOT_CONFIG}
            />
          ) : (
            <p className={styles.chartEmpty}>
              <Trans>No realized sales in this period.</Trans>
            </p>
          ))}
      </div>
    </section>
  );
}
