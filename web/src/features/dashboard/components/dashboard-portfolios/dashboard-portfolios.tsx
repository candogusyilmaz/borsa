import { useDisclosure } from '@mantine/hooks';
import { useState } from 'react';
import type { components } from '~/api/schema';
import { CreatePortfolioModal } from '~/features/portfolios/workflows/create-portfolio-button';
import { PositionInspector } from '~/features/positions/components/positions-view/position-inspector';
import styles from './dashboard-portfolios.module.css';
import { LinkedPortfolios } from './linked-portfolios';
import { TopPositions } from './top-positions';

export function DashboardPortfolios({ dashboard }: { dashboard: components['schemas']['DashboardView'] }) {
  const [creating, creation] = useDisclosure();
  const [positionId, selectPosition] = useState<string>();
  const position = dashboard.topPositions.find(({ position }) => position.id === positionId)?.position;
  const { reportingCurrency: currency, linkedPortfolios, topPositions, valuation } = dashboard;
  const partialValuation = valuation.valuedPositionCount < valuation.openPositionCount;

  return (
    <>
      <div className={styles.detailGrid}>
        <LinkedPortfolios
          linkedPortfolios={linkedPortfolios}
          currency={currency}
          canCreatePortfolio={Boolean(dashboard.isDefault)}
          onCreatePortfolio={creation.open}
        />
        <TopPositions
          topPositions={topPositions}
          currency={currency}
          partialValuation={partialValuation}
          onSelectPosition={selectPosition}
        />
      </div>
      <CreatePortfolioModal opened={creating} close={creation.close} />
      <PositionInspector position={position} onClose={() => selectPosition(undefined)} />
    </>
  );
}
