import { useLingui } from '@lingui/react/macro';
import { PortfolioActions } from '../components/portfolio-actions';
import { PortfolioMenu } from '../components/portfolio-menu/portfolio-menu';
import { PortfolioOverview } from '../components/portfolio-overview/portfolio-overview';
import { PortfolioSectionsDesktop } from '../components/portfolio-sections/portfolio-sections.desktop';
import { PortfolioSelector } from '../components/portfolio-selector/portfolio-selector';
import type { PortfolioViewModel } from '../hooks/use-portfolio-view';
import styles from './portfolio-page.module.css';

export function PortfolioPageDesktop({ model }: { model: PortfolioViewModel }) {
  const { t } = useLingui();

  return (
    <div className={styles.page}>
      <div className={styles.heading}>
        <div className={styles.titleGroup}>
          <h1>
            <PortfolioSelector className={styles.titleButton}>{model.name || t`Portfolio`}</PortfolioSelector>
          </h1>
          <PortfolioMenu portfolioId={model.portfolioId} portfolioName={model.name} disabled={model.report.isError} />
        </div>
        <PortfolioActions portfolioId={model.portfolioId} disabled={model.report.isError} />
      </div>
      <PortfolioOverview
        query={model.report}
        positions={model.positions}
        onOpenPosition={model.openPosition}
        highlight={model.highlight}
        expandedAllocations={model.expandedAllocations}
        onToggleAllocationExpanded={model.toggleAllocationExpanded}
      />
      <PortfolioSectionsDesktop model={model} />
    </div>
  );
}
