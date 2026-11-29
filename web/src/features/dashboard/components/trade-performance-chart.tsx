import { Plural, Trans, useLingui } from '@lingui/react/macro';
import { Button, SegmentedControl, Select, Skeleton, VisuallyHidden } from '@mantine/core';
import { useClickOutside } from '@mantine/hooks';
import { useId, useState } from 'react';
import { Area, Bar, CartesianGrid, ComposedChart, Rectangle, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { getFinanceTone } from '~/shared/format/finance-tone';
import { useFormat } from '~/shared/format/use-format';
import type { ChartRange, DashboardModel, PerformanceGrouping, PerformancePoint } from '../hooks/use-dashboard-view';
import styles from '../pages/dashboard-page.module.css';

type ChartMode = 'cumulative' | 'periodic';

const profitColor = 'var(--app-finance-profit)';
const lossColor = 'var(--app-finance-loss)';
const axisColor = 'var(--app-border-strong)';

export function TradePerformanceChart({ model, currency, isMobile }: { model: DashboardModel; currency: string; isMobile: boolean }) {
  const { t } = useLingui();
  const format = useFormat();
  const [mode, setMode] = useState<ChartMode>('cumulative');
  const [showBars, setShowBars] = useState(true);
  const { series: trades, range, points, periodicGrouping: grouping } = model;
  const total = trades.data?.total;
  const cumulative = total?.profit == null ? '—' : format.currency(total.profit, { currency });
  const count = total?.saleCount ?? 0;
  const rangeLabel = range === 'ALL' ? t`Cumulative total` : range === 'SIX_MONTHS' ? t`Last 6 months` : t`Last 3 months`;
  const periodicLabel = grouping === 'month' ? t`Monthly` : t`Weekly`;

  return (
    <section className={styles.performance} aria-labelledby="performance-title">
      <div className={styles.chartHeader}>
        <div className={styles.sectionTitle}>
          <div className={styles.chartTitle}>
            <h2 id="performance-title">{isMobile ? <Trans>Realized profit chart</Trans> : <Trans>Realized performance</Trans>}</h2>
            {trades.isSuccess && (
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
          {trades.isSuccess && count > 0 && (
            <output className={styles.chartSummary}>
              <strong className={styles.chartTotal} data-tone={getFinanceTone(total?.profit ?? undefined)}>
                {cumulative}
              </strong>
              {rangeLabel}
              {total && total.coveredSaleCount !== count && (
                <span>
                  <Trans comment="Coverage of realized sale projections in the chart">
                    {total.coveredSaleCount} of {count} sales covered
                  </Trans>
                </span>
              )}
            </output>
          )}
        </div>
        <div className={styles.chartControls}>
          {isMobile && (
            <button className={styles.barsToggle} type="button" aria-pressed={showBars} onClick={() => setShowBars((current) => !current)}>
              <Trans comment="Toggles the period profit/loss bars over the dashboard’s running total line">Bars</Trans>
            </button>
          )}
          <SegmentedControl<ChartRange>
            size="xs"
            className={styles.chartRange}
            aria-label={t`Performance period`}
            value={range}
            onChange={model.setChartRange}
            data={[
              { value: 'THREE_MONTHS', label: t({ message: '3M', comment: 'Compact chart filter for the last three months' }) },
              { value: 'SIX_MONTHS', label: t({ message: '6M', comment: 'Compact chart filter for the last six months' }) },
              { value: 'ALL', label: t`All` }
            ]}
          />
          {model.currencies.length > 1 && (
            <Select
              size="xs"
              className={isMobile ? styles.chartCurrency : undefined}
              aria-label={t`Realized P&L currency`}
              value={currency}
              data={model.currencies}
              allowDeselect={false}
              onChange={(selected) => model.setCurrency(selected ?? undefined)}
            />
          )}
          {!isMobile && (
            <SegmentedControl<ChartMode>
              size="xs"
              className={styles.chartMode}
              aria-label={t`Chart view`}
              value={mode}
              onChange={setMode}
              data={[
                { value: 'cumulative', label: t`Cumulative` },
                { value: 'periodic', label: periodicLabel }
              ]}
            />
          )}
        </div>
      </div>
      <div className={styles.chartSurface}>
        {trades.isPending && <Skeleton className={styles.chart} aria-label={t`Loading performance chart`} />}
        {trades.isError && (
          <div className={styles.state}>
            <p role="alert">
              <Trans>Could not load realized performance.</Trans>
            </p>
            <Button variant="default" onClick={() => void trades.refetch()}>
              <Trans>Try again</Trans>
            </Button>
          </div>
        )}
        {trades.isSuccess &&
          (count > 0 ? (
            <PerformancePlot
              points={points}
              currency={currency}
              mode={isMobile ? 'cumulative' : mode}
              grouping={grouping}
              isMobile={isMobile}
              showBars={showBars}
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

function PerformancePlot({
  points,
  currency,
  mode,
  grouping,
  isMobile,
  showBars
}: {
  points: PerformancePoint[];
  currency: string;
  mode: ChartMode;
  grouping: PerformanceGrouping;
  isMobile: boolean;
  showBars: boolean;
}) {
  const { t } = useLingui();
  const format = useFormat();
  const id = useId();
  const [tooltipDismissed, setTooltipDismissed] = useState(false);
  const plot = useClickOutside<HTMLDivElement>(() => setTooltipDismissed(true), null, undefined, isMobile);
  const fillId = `${id}-fill`;
  const strokeId = `${id}-stroke`;
  const helpId = `${id}-help`;
  const isCumulative = mode === 'cumulative';
  let max = 0;
  let min = 0;
  if (isCumulative) {
    for (const { cumulative } of points) {
      if (cumulative == null) continue;
      max = Math.max(max, cumulative);
      min = Math.min(min, cumulative);
    }
  }

  const zeroOffset = max === min ? 0 : max / (max - min);
  const mixed = !isMobile && max > 0 && min < 0;
  const lineColor = isMobile ? 'var(--app-accent)' : mixed ? `url(#${strokeId})` : max > 0 ? profitColor : min < 0 ? lossColor : axisColor;
  const chartLabel = isCumulative ? t`Cumulative realized profit and loss` : t`Realized profit and loss by period`;

  return (
    <div className={styles.chart} ref={plot} onFocusCapture={() => setTooltipDismissed(false)}>
      <VisuallyHidden id={helpId}>
        <Trans>Use the left and right arrow keys to browse chart values.</Trans>
      </VisuallyHidden>
      <ResponsiveContainer width="100%" height="100%" minWidth={0}>
        <ComposedChart
          aria-label={chartLabel}
          aria-describedby={helpId}
          accessibilityLayer
          data={points}
          onClick={isMobile ? () => setTooltipDismissed(false) : undefined}
          margin={isMobile ? { top: 8, right: 4, bottom: 0, left: 0 } : { top: 8, right: 12, bottom: 0, left: 5 }}>
          {isCumulative && (
            <defs>
              {mixed && (
                <linearGradient id={strokeId} x1="0" y1="0" x2="0" y2="1">
                  <stop offset={0} stopColor={profitColor} />
                  <stop offset={zeroOffset} stopColor={profitColor} />
                  <stop offset={zeroOffset} stopColor={lossColor} />
                  <stop offset={1} stopColor={lossColor} />
                </linearGradient>
              )}
              <linearGradient id={fillId} x1="0" y1="0" x2="0" y2="1">
                {isMobile ? (
                  <>
                    <stop offset={0} stopColor={lineColor} stopOpacity={0.22} />
                    <stop offset={1} stopColor={lineColor} stopOpacity={0.02} />
                  </>
                ) : (
                  <>
                    {max > 0 && <stop offset={0} stopColor={profitColor} stopOpacity={0.22} />}
                    {max > 0 && <stop offset={zeroOffset} stopColor={profitColor} stopOpacity={0.01} />}
                    {min < 0 && <stop offset={zeroOffset} stopColor={lossColor} stopOpacity={0.01} />}
                    {min < 0 && <stop offset={1} stopColor={lossColor} stopOpacity={0.22} />}
                  </>
                )}
              </linearGradient>
            </defs>
          )}
          <CartesianGrid vertical={false} stroke={axisColor} strokeOpacity={0.35} strokeDasharray="3 3" />
          <XAxis
            dataKey="tickLabel"
            type="category"
            scale={isMobile ? 'auto' : isCumulative ? 'point' : 'band'}
            interval="preserveStartEnd"
            minTickGap={isMobile ? 14 : 36}
            padding={isMobile ? { left: 4, right: 8 } : { left: 8, right: 14 }}
            tick={{ fill: 'var(--mantine-color-dimmed)', fontSize: isMobile ? 10 : 11 }}
            tickLine={false}
            axisLine={false}
          />
          <YAxis
            width="auto"
            includeHidden={isMobile}
            domain={['auto', 'auto']}
            tickFormatter={(value: number) => format.toCurrency(value, true, currency, 0, 1)}
            tick={{ fill: 'var(--mantine-color-dimmed)', fontSize: isMobile ? 10 : 11.5 }}
            tickLine={false}
            axisLine={false}
            tickCount={4}
          />
          <ReferenceLine y={0} ifOverflow="extendDomain" stroke={axisColor} strokeDasharray="4 4" strokeOpacity={0.8} />
          <Tooltip
            active={isMobile && tooltipDismissed ? false : undefined}
            trigger={isMobile ? 'click' : 'hover'}
            isAnimationActive={false}
            cursor={isCumulative ? { stroke: axisColor } : { fill: 'var(--app-surface-secondary)', fillOpacity: 0.55 }}
            content={({ active, payload }) => {
              const point = payload[0]?.payload as PerformancePoint | undefined;
              return active && point ? (
                <PerformanceTooltip point={point} currency={currency} grouping={grouping} isMobile={isMobile} />
              ) : null;
            }}
          />
          {(isMobile || !isCumulative) && (
            <Bar
              dataKey="periodPnl"
              name={t`Period P&L`}
              hide={isMobile && !showBars}
              maxBarSize={isMobile ? 14 : 28}
              isAnimationActive={false}
              shape={({ value, x, y, width, height }) => {
                const negative = (typeof value === 'number' ? value : value[1]) < 0;
                // Recharts gives losses a signed height. Normalize it so the rounded corners stay at the value end.
                return (
                  <Rectangle
                    x={x}
                    y={Math.min(y, y + height)}
                    width={width}
                    height={Math.abs(height)}
                    fill={isMobile ? lineColor : negative ? lossColor : profitColor}
                    fillOpacity={isMobile ? 0.34 : 0.82}
                    radius={negative ? [0, 0, 4, 4] : [4, 4, 0, 0]}
                  />
                );
              }}
            />
          )}
          {isCumulative && (
            <Area
              type="linear"
              dataKey="cumulative"
              name={t`Cumulative`}
              fill={max === min ? 'none' : `url(#${fillId})`}
              fillOpacity={1}
              stroke={lineColor}
              strokeWidth={2}
              baseValue={0}
              dot={points.length === 1}
              activeDot={{ r: 4, strokeWidth: 0, fill: 'var(--mantine-color-text)' }}
              isAnimationActive={false}
            />
          )}
        </ComposedChart>
      </ResponsiveContainer>
    </div>
  );
}

function PerformanceTooltip({
  point,
  currency,
  grouping,
  isMobile
}: {
  point: PerformancePoint;
  currency: string;
  grouping: PerformanceGrouping;
  isMobile: boolean;
}) {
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
    <output className={styles.tooltip}>
      <time dateTime={new Date(point.date).toISOString()}>{title}</time>
      <span className={styles.tooltipRow}>
        <span>
          {isMobile ? <Trans comment="Realized gain or loss in the selected chart bucket">Period result</Trans> : <Trans>Period P&L</Trans>}
        </span>
        <strong data-tone={getFinanceTone(point.periodPnl ?? undefined)}>
          {point.periodPnl == null ? t`Unavailable` : format.toCurrency(point.periodPnl, false, currency)}
        </strong>
      </span>
      <span className={styles.tooltipRow}>
        <span>
          {isMobile ? (
            <Trans comment="Running total of realized gains and losses through the selected chart bucket">Total so far</Trans>
          ) : (
            <Trans>Cumulative P&L</Trans>
          )}
        </span>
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
