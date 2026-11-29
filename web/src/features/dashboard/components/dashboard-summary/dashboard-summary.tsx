import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import { DashboardSummaryDesktop } from './dashboard-summary.desktop';
import { DashboardSummaryMobile } from './dashboard-summary.mobile';
import { type DashboardView, useDashboardSummary } from './use-dashboard-summary';

export function DashboardSummary({ dashboard }: { dashboard: DashboardView }) {
  const isMobile = useIsMobile();
  const model = useDashboardSummary(dashboard);

  return isMobile ? <DashboardSummaryMobile model={model} /> : <DashboardSummaryDesktop model={model} />;
}
