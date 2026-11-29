import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import type { DashboardModel } from '../../hooks/use-dashboard-view';
import { TradePerformanceChartDesktop } from './trade-performance-chart.desktop';
import { TradePerformanceChartMobile } from './trade-performance-chart.mobile';
import { usePerformanceChart } from './use-performance-chart';

export function TradePerformanceChart({ model, currency }: { model: DashboardModel; currency: string }) {
  const isMobile = useIsMobile();
  const chart = usePerformanceChart(model, currency);

  return isMobile ? <TradePerformanceChartMobile chart={chart} /> : <TradePerformanceChartDesktop chart={chart} />;
}
