import { Trans, useLingui } from '@lingui/react/macro';
import { Button, Skeleton } from '@mantine/core';
import { InlineState } from '~/shared/components/inline-state/inline-state';
import { DashboardHeader } from '../components/dashboard-header/dashboard-header';
import { DashboardPortfolios } from '../components/dashboard-portfolios/dashboard-portfolios';
import { DashboardSummary } from '../components/dashboard-summary/dashboard-summary';
import { TradePerformanceChart } from '../components/trade-performance-chart/trade-performance-chart';
import { useDashboardView } from '../hooks/use-dashboard-view';
import styles from './dashboard-page.module.css';

export function DashboardPage() {
  const { t } = useLingui();
  const model = useDashboardView();
  const dashboard = model.dashboard.data;

  return (
    <div className={styles.page}>
      <DashboardHeader model={model} />
      {!model.selected && (
        <InlineState className={styles.state}>
          <Trans>Create a dashboard to track your balance and realized performance.</Trans>
        </InlineState>
      )}
      {model.selected && model.dashboard.isPending && <Skeleton h={154} aria-label={t`Loading dashboard`} />}
      {model.selected && model.dashboard.isError && (
        <InlineState
          className={styles.state}
          error
          action={
            <Button variant="default" onClick={() => void model.dashboard.refetch()}>
              <Trans>Try again</Trans>
            </Button>
          }>
          <Trans>Could not load this dashboard.</Trans>
        </InlineState>
      )}
      {dashboard && (
        <>
          <DashboardSummary dashboard={dashboard} />
          {model.currency && <TradePerformanceChart model={model} currency={model.currency} />}
          <DashboardPortfolios key={dashboard.id} dashboard={dashboard} />
        </>
      )}
    </div>
  );
}
