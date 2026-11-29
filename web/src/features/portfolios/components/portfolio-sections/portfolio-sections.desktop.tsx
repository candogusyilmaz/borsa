import { Plural, Trans } from '@lingui/react/macro';
import { PositionsView } from '~/features/positions/components/positions-view/positions-view';
import { TradesList } from '~/features/trades/components/trades-list/trades-list';
import type { PortfolioViewModel } from '../../hooks/use-portfolio-view';
import { EarningsOverview } from '../earnings-overview/earnings-overview';
import styles from './portfolio-sections.desktop.module.css';

export function PortfolioSectionsDesktop({ model }: { model: PortfolioViewModel }) {
  return (
    <div className={styles.sections}>
      <section aria-labelledby="portfolio-positions-title">
        <div className={styles.sectionHeading}>
          <h2 id="portfolio-positions-title">
            <Trans>Active positions</Trans>
          </h2>
          {model.openPositionCount != null && (
            <span>
              <Plural value={model.openPositionCount} one="# open position" other="# open positions" />
            </span>
          )}
          {!!model.openPositionCount && (
            <span className={styles.positionHint}>
              <Trans>Click a row for details</Trans>
            </span>
          )}
        </div>
        <PositionsView
          portfolioId={model.portfolioId}
          model={model.positionsView}
          onOpenPosition={model.openPosition}
          allocations={model.allocations}
          highlight={model.highlight}
        />
      </section>
      <section aria-labelledby="portfolio-earnings-title">
        <h2 id="portfolio-earnings-title">
          <Trans>Earnings</Trans>
        </h2>
        <EarningsOverview portfolioId={model.portfolioId} profit={model.profitByCurrency} model={model.earnings} />
      </section>
      <section aria-labelledby="portfolio-trades-title">
        <TradesList portfolioId={model.portfolioId} model={model.trades} headingId="portfolio-trades-title" />
      </section>
    </div>
  );
}
