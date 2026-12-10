import { Trans, useLingui } from '@lingui/react/macro';
import { VisuallyHidden } from '@mantine/core';
import { useClickOutside } from '@mantine/hooks';
import clsx from 'clsx';
import { useId, useState } from 'react';
import { Area, Bar, CartesianGrid, ComposedChart, Rectangle, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { useFormat } from '~/shared/format/use-format';
import type { PerformanceGrouping, PerformancePoint } from '../../hooks/use-dashboard-view';
import { PerformanceTooltip, type PerformanceTooltipLabels } from './performance-tooltip';
import styles from './trade-performance-chart.module.css';
import type { ChartMode } from './use-performance-chart';

const PROFIT_COLOR = 'var(--app-finance-profit)';
const LOSS_COLOR = 'var(--app-finance-loss)';
const AXIS_COLOR = 'var(--app-border-strong)';

export interface PerformancePlotConfig {
  colorScheme: 'accent' | 'semantic';
  overlayBarsOnCumulative: boolean;
  tooltipTrigger: 'click' | 'hover';
  dismissTooltipOnOutsideClick: boolean;
  margin: { top: number; right: number; bottom: number; left: number };
  xAxisScale: 'auto' | 'mode';
  xAxisMinTickGap: number;
  xAxisPadding: { left: number; right: number };
  xAxisFontSize: number;
  yAxisFontSize: number;
  yAxisIncludeHidden: boolean;
  maxBarSize: number;
  barFillOpacity: number;
  tooltipLabels: PerformanceTooltipLabels;
  chartClassName?: string;
  tooltipClassName?: string;
}

interface PerformancePlotProps {
  points: PerformancePoint[];
  currency: string;
  mode: ChartMode;
  grouping: PerformanceGrouping;
  showBars: boolean;
  config: PerformancePlotConfig;
}

export function PerformancePlot({ points, currency, mode, grouping, showBars, config }: PerformancePlotProps) {
  const { t } = useLingui();
  const format = useFormat();
  const id = useId();
  const [tooltipDismissed, setTooltipDismissed] = useState(false);
  const plot = useClickOutside<HTMLDivElement>(() => setTooltipDismissed(true), null, undefined, config.dismissTooltipOnOutsideClick);
  const fillId = `${id}-fill`;
  const strokeId = `${id}-stroke`;
  const helpId = `${id}-help`;
  const isCumulative = mode === 'cumulative';
  const isAccent = config.colorScheme === 'accent';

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
  const mixed = !isAccent && max > 0 && min < 0;
  const lineColor = isAccent
    ? 'var(--app-accent)'
    : mixed
      ? `url(#${strokeId})`
      : max > 0
        ? PROFIT_COLOR
        : min < 0
          ? LOSS_COLOR
          : AXIS_COLOR;
  const chartLabel = isCumulative ? t`Cumulative realized profit and loss` : t`Realized profit and loss by period`;
  const xAxisScale = config.xAxisScale === 'auto' ? 'auto' : isCumulative ? 'point' : 'band';
  const renderBars = config.overlayBarsOnCumulative || !isCumulative;
  const hasPlottablePoint = points.some((point) => (isCumulative ? point.cumulative != null : point.periodPnl != null));

  if (!hasPlottablePoint) {
    return (
      <p className={styles.chartEmpty}>
        <Trans>Realized results are unavailable for sales in this period.</Trans>
      </p>
    );
  }

  return (
    <div className={clsx(styles.chart, config.chartClassName)} ref={plot} onFocusCapture={() => setTooltipDismissed(false)}>
      <VisuallyHidden id={helpId}>
        <Trans>Use the left and right arrow keys to browse chart values.</Trans>
      </VisuallyHidden>
      <ResponsiveContainer width="100%" height="100%" minWidth={0}>
        <ComposedChart
          aria-label={chartLabel}
          aria-describedby={helpId}
          accessibilityLayer
          data={points}
          onClick={config.dismissTooltipOnOutsideClick ? () => setTooltipDismissed(false) : undefined}
          margin={config.margin}>
          {isCumulative && (
            <defs>
              {mixed && (
                <linearGradient id={strokeId} x1="0" y1="0" x2="0" y2="1">
                  <stop offset={0} stopColor={PROFIT_COLOR} />
                  <stop offset={zeroOffset} stopColor={PROFIT_COLOR} />
                  <stop offset={zeroOffset} stopColor={LOSS_COLOR} />
                  <stop offset={1} stopColor={LOSS_COLOR} />
                </linearGradient>
              )}
              <linearGradient id={fillId} x1="0" y1="0" x2="0" y2="1">
                {isAccent ? (
                  <>
                    <stop offset={0} stopColor={lineColor} stopOpacity={0.22} />
                    <stop offset={1} stopColor={lineColor} stopOpacity={0.02} />
                  </>
                ) : (
                  <>
                    {max > 0 && <stop offset={0} stopColor={PROFIT_COLOR} stopOpacity={0.22} />}
                    {max > 0 && <stop offset={zeroOffset} stopColor={PROFIT_COLOR} stopOpacity={0.01} />}
                    {min < 0 && <stop offset={zeroOffset} stopColor={LOSS_COLOR} stopOpacity={0.01} />}
                    {min < 0 && <stop offset={1} stopColor={LOSS_COLOR} stopOpacity={0.22} />}
                  </>
                )}
              </linearGradient>
            </defs>
          )}
          <CartesianGrid vertical={false} stroke={AXIS_COLOR} strokeOpacity={0.35} strokeDasharray="3 3" />
          <XAxis
            dataKey="tickLabel"
            type="category"
            scale={xAxisScale}
            interval="preserveStartEnd"
            minTickGap={config.xAxisMinTickGap}
            padding={config.xAxisPadding}
            tick={{ fill: 'var(--mantine-color-dimmed)', fontSize: config.xAxisFontSize }}
            tickLine={false}
            axisLine={false}
          />
          <YAxis
            width="auto"
            includeHidden={config.yAxisIncludeHidden}
            domain={['auto', 'auto']}
            tickFormatter={(value: number) => format.toCurrency(value, true, currency, 0, 1)}
            tick={{ fill: 'var(--mantine-color-dimmed)', fontSize: config.yAxisFontSize }}
            tickLine={false}
            axisLine={false}
            tickCount={4}
          />
          <ReferenceLine y={0} ifOverflow="extendDomain" stroke={AXIS_COLOR} strokeDasharray="4 4" strokeOpacity={0.8} />
          <Tooltip
            active={config.dismissTooltipOnOutsideClick && tooltipDismissed ? false : undefined}
            trigger={config.tooltipTrigger}
            isAnimationActive={false}
            cursor={isCumulative ? { stroke: AXIS_COLOR } : { fill: 'var(--app-surface-secondary)', fillOpacity: 0.55 }}
            content={({ active, payload }) => {
              const point = payload[0]?.payload as PerformancePoint | undefined;
              return active && point ? (
                <PerformanceTooltip
                  point={point}
                  currency={currency}
                  grouping={grouping}
                  labels={config.tooltipLabels}
                  className={config.tooltipClassName}
                />
              ) : null;
            }}
          />
          {renderBars && (
            <Bar
              dataKey="periodPnl"
              name={t`Period P&L`}
              hide={config.overlayBarsOnCumulative && !showBars}
              maxBarSize={config.maxBarSize}
              isAnimationActive={false}
              shape={({ value, x, y, width, height }) => {
                const numericValue = typeof value === 'number' ? value : Array.isArray(value) ? value[1] : null;
                if (numericValue == null) return null;
                const negative = numericValue < 0;
                // Recharts gives losses a signed height. Normalize it so the rounded corners stay at the value end.
                return (
                  <Rectangle
                    x={x}
                    y={Math.min(y, y + height)}
                    width={width}
                    height={Math.abs(height)}
                    fill={isAccent ? lineColor : negative ? LOSS_COLOR : PROFIT_COLOR}
                    fillOpacity={config.barFillOpacity}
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
              dot={(dotProps) => {
                const { cx, cy, index, value } = dotProps;
                if (value == null || cx == null || cy == null) return <g key={`dot-${index}`} />;
                const isolated = points.length === 1 || (points[index - 1]?.cumulative == null && points[index + 1]?.cumulative == null);
                if (!isolated) return <g key={`dot-${index}`} />;
                const dotFill = value > 0 ? PROFIT_COLOR : value < 0 ? LOSS_COLOR : AXIS_COLOR;
                return <circle key={`dot-${index}`} cx={cx} cy={cy} r={3.5} fill={dotFill} />;
              }}
              activeDot={{ r: 4, strokeWidth: 0, fill: 'var(--mantine-color-text)' }}
              isAnimationActive={false}
            />
          )}
        </ComposedChart>
      </ResponsiveContainer>
    </div>
  );
}
