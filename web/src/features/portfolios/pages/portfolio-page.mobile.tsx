import { useLingui } from '@lingui/react/macro';
import { IconChevronDown } from '@tabler/icons-react';
import { PortfolioActions } from '../components/portfolio-actions';
import { PortfolioMenu } from '../components/portfolio-menu/portfolio-menu';
import { PortfolioOverview } from '../components/portfolio-overview/portfolio-overview';
import { PortfolioSectionsMobile } from '../components/portfolio-sections/portfolio-sections.mobile';
import { PortfolioSelector } from '../components/portfolio-selector/portfolio-selector';
import type { PortfolioViewModel } from '../hooks/use-portfolio-view';
import styles from './portfolio-page.module.css';

export function PortfolioPageMobile({ model }: { model: PortfolioViewModel }) {
  const { t } = useLingui();

  return (
    <div className={styles.page}>
      <div className={styles.titleGroup}>
        <h1>
          <PortfolioSelector className={styles.titleButton}>
            {model.name || t`Portfolio`}
            <IconChevronDown size={16} stroke={1.75} aria-hidden="true" />
          </PortfolioSelector>
        </h1>
        <PortfolioMenu portfolioId={model.portfolioId} portfolioName={model.name} disabled={model.report.isError} />
      </div>
      <PortfolioOverview query={model.report} positions={model.positions} />
      <PortfolioActions portfolioId={model.portfolioId} disabled={model.report.isError} />
      <PortfolioSectionsMobile model={model} />
    </div>
  );
}
