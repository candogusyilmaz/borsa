import { Trans, useLingui } from '@lingui/react/macro';
import { IconArrowRight } from '@tabler/icons-react';
import { Link } from '@tanstack/react-router';
import type { components } from '~/api/schema';
import { TickerAvatar } from '~/shared/components/ticker-avatar/ticker-avatar';
import { getFinanceTone } from '~/shared/format/finance-tone';
import { useFormat } from '~/shared/format/use-format';
import styles from './dashboard-portfolios.module.css';

type DashboardView = components['schemas']['DashboardView'];

interface TopPositionsProps {
  topPositions: DashboardView['topPositions'];
  currency: string;
  partialValuation: boolean;
  onSelectPosition: (positionId: string) => void;
}

export function TopPositions({ topPositions, currency, partialValuation, onSelectPosition }: TopPositionsProps) {
  const { t } = useLingui();
  const format = useFormat();

  return (
    <section aria-labelledby="dashboard-positions-title">
      <div className={styles.sectionHeading}>
        <div>
          <h2 id="dashboard-positions-title">
            <Trans>Top positions</Trans>
          </h2>
          {topPositions.length > 0 && (
            <small>
              <Trans comment="Highlighted investments are ranked by the value of each holding">By value</Trans>
            </small>
          )}
        </div>
        <Link to="/positions" className={styles.sectionLink} aria-label={t`View all positions`}>
          <Trans comment="Link from the dashboard to the full investment positions list">All</Trans>
          <IconArrowRight size={13} aria-hidden="true" />
        </Link>
      </div>
      {topPositions.length ? (
        <ul className={styles.detailList}>
          {topPositions.map(({ position, marketValue }) => (
            <li key={position.id}>
              <button type="button" className={styles.detailRow} aria-haspopup="dialog" onClick={() => onSelectPosition(position.id)}>
                <span className={styles.positionName}>
                  <TickerAvatar symbol={position.asset.symbol} size="md" />
                  <span className={styles.positionIdentity}>
                    <strong>{position.asset.symbol}</strong>
                    <small title={position.portfolio.name}>{position.asset.name}</small>
                  </span>
                </span>
                <span className={styles.detailValue}>
                  <strong title={format.toCurrency(marketValue, false, currency)}>{format.toCurrency(marketValue, true, currency)}</strong>
                  {position.quote?.marketChangePercentage != null && (
                    <small
                      data-tone={getFinanceTone(position.quote.marketChangePercentage)}
                      title={t({
                        comment: 'Date and time of the quoted price move',
                        message: `Price change as of ${format.toShortDateTime(new Date(position.quote.observedAt))}`
                      })}>
                      {format.toLocalePercentage(position.quote.marketChangePercentage, 2, { signDisplay: 'exceptZero' })}{' '}
                      <Trans comment="Change in the asset price from the previous close">price change</Trans>
                    </small>
                  )}
                </span>
              </button>
            </li>
          ))}
        </ul>
      ) : (
        <p className={styles.listNote}>
          {partialValuation ? t`Ranking requires complete valuation.` : t`No open positions in linked portfolios.`}
        </p>
      )}
    </section>
  );
}
