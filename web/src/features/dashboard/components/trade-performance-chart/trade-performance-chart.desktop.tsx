import { msg } from '@lingui/core/macro';
import { Plural, Trans, useLingui } from '@lingui/react/macro';
import { Button, SegmentedControl, Select, Skeleton } from '@mantine/core';
import { InlineState } from '~/shared/components/inline-state/inline-state';
import type { ChartRange } from '../../hooks/use-dashboard-view';
import { PerformancePlot, type PerformancePlotConfig } from './performance-plot';
import desktopStyles from './trade-performance-chart.desktop.module.css';
import styles from './trade-performance-chart.module.css';
import type { ChartMode, PerformanceChartModel } from './use-performance-chart';

const DESKTOP_PLOT_CONFIG: PerformancePlotConfig = {
  colorScheme: 'semantic',
  overlayBarsOnCumulative: false,
  tooltipTrigger: 'hover',
  dismissTooltipOnOutsideClick: false,
  margin: { top: 8, right: 12, bottom: 0, left: 5 },
  xAxisScale: 'mode',
  xAxisMinTickGap: 36,
  xAxisPadding: { left: 8, right: 14 },
  xAxisFontSize: 11,
  yAxisFontSize: 11.5,
  yAxisIncludeHidden: false,
  maxBarSize: 28,
  barFillOpacity: 0.82,
  tooltipLabels: {
    period: msg`Period P&L`,
    cumulative: msg`Cumulative P&L`
  }
};

export function TradePerformanceChartDesktop({ chart }: { chart: PerformanceChartModel }) {
  const { t } = useLingui();
  const { count } = chart;

  return (
    <section className={styles.performance} aria-labelledby="performance-title">
      <div className={styles.chartHeader}>
        <div className={styles.sectionTitle}>
          <div className={styles.chartTitle}>
            <h2 id="performance-title">
              <Trans>Realized performance</Trans>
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
              <strong className={styles.chartTotal} data-tone={chart.totalTone}>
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
        <div className={styles.chartControls}>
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
          <SegmentedControl<ChartMode>
            size="xs"
            className={desktopStyles.chartMode}
            aria-label={t`Chart view`}
            value={chart.mode}
            onChange={chart.setMode}
            data={chart.modeOptions}
          />
        </div>
      </div>
      <div className={styles.chartSurface}>
        {chart.trades.isPending && (
          <output className={styles.loadingState} aria-label={t`Loading performance chart`}>
            <Skeleton className={styles.chart} />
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
              mode={chart.mode}
              grouping={chart.grouping}
              showBars={false}
              config={DESKTOP_PLOT_CONFIG}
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
