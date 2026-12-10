import { Trans, useLingui } from '@lingui/react/macro';
import { Tabs } from '@mantine/core';
import { PositionsView } from '~/features/positions/components/positions-view/positions-view';
import { TradesList } from '~/features/trades/components/trades-list/trades-list';
import type { PortfolioViewModel } from '../../hooks/use-portfolio-view';
import { EarningsOverview } from '../earnings-overview/earnings-overview';
import { PortfolioAllocation } from '../portfolio-overview/portfolio-overview';
import styles from './portfolio-sections.mobile.module.css';

export function PortfolioSectionsMobile({ model }: { model: PortfolioViewModel }) {
  const { t } = useLingui();

  return (
    <Tabs
      value={model.tab}
      onChange={model.setTab}
      variant="unstyled"
      classNames={{ list: styles.tabs, tab: styles.tab, panel: styles.panel }}>
      <Tabs.List aria-label={t`Portfolio sections`} grow>
        <Tabs.Tab value="positions">
          <Trans>Positions</Trans>
        </Tabs.Tab>
        <Tabs.Tab value="earnings">
          <Trans>Earnings</Trans>
        </Tabs.Tab>
        <Tabs.Tab value="trades">
          <Trans>Trades</Trans>
        </Tabs.Tab>
      </Tabs.List>
      <Tabs.Panel value="positions">
        <div className={styles.mobilePositions}>
          <PortfolioAllocation
            valuations={model.valuations}
            positions={model.positions}
            onOpenPosition={model.openPosition}
            highlight={model.highlight}
            expandedAllocations={model.expandedAllocations}
            onToggleAllocationExpanded={model.toggleAllocationExpanded}
          />
          <PositionsView
            portfolioId={model.portfolioId}
            model={model.positionsView}
            onOpenPosition={model.openPosition}
            allocations={model.allocations}
            highlight={model.highlight}
          />
        </div>
      </Tabs.Panel>
      <Tabs.Panel value="earnings">
        <EarningsOverview portfolioId={model.portfolioId} profit={model.profitByCurrency} model={model.earnings} />
      </Tabs.Panel>
      <Tabs.Panel value="trades">
        <TradesList portfolioId={model.portfolioId} model={model.trades} />
      </Tabs.Panel>
    </Tabs>
  );
}
