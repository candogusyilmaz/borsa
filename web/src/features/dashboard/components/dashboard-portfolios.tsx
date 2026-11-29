import { Plural, Trans, useLingui } from '@lingui/react/macro';
import { useDisclosure } from '@mantine/hooks';
import { IconArrowRight, IconChevronRight, IconPlus } from '@tabler/icons-react';
import { Link } from '@tanstack/react-router';
import { useState } from 'react';
import type { components } from '~/api/schema';
import { CreatePortfolioModal } from '~/features/portfolios/workflows/create-portfolio-button';
import { PositionInspector } from '~/features/positions/components/positions-view/position-inspector';
import { TickerAvatar } from '~/shared/components/ticker-avatar/ticker-avatar';
import { getFinanceTone } from '~/shared/format/finance-tone';
import { useFormat } from '~/shared/format/use-format';
import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import styles from '../pages/dashboard-page.module.css';

export function DashboardPortfolios({ dashboard }: { dashboard: components['schemas']['DashboardView'] }) {
  const { t } = useLingui();
  const format = useFormat();
  const isMobile = useIsMobile();
  const [creating, creation] = useDisclosure();
  const [positionId, selectPosition] = useState<string>();
  const position = dashboard.topPositions.find(({ position }) => position.id === positionId)?.position;
  const { reportingCurrency: currency, linkedPortfolios, topPositions, valuation } = dashboard;
  const partial = valuation.valuedPositionCount < valuation.openPositionCount;

  return (
    <>
      <div className={styles.detailGrid}>
        <section aria-labelledby="dashboard-portfolios-title">
          <div className={styles.sectionHeading}>
            <div>
              <h2 id="dashboard-portfolios-title">
                <Trans>Linked portfolios</Trans>
              </h2>
              <small>{format.number(linkedPortfolios.length)}</small>
            </div>
            {dashboard.isDefault && (
              <button type="button" className={styles.sectionLink} aria-label={t`New portfolio`} onClick={creation.open}>
                <IconPlus size={13} aria-hidden="true" />
                {isMobile ? <Trans comment="Short label for the button to create a portfolio">New</Trans> : <Trans>New portfolio</Trans>}
              </button>
            )}
          </div>
          {linkedPortfolios.length ? (
            <ul className={styles.detailList}>
              {linkedPortfolios.map(({ id, name, valuation: member, weightPercentage }) => (
                <li key={id}>
                  <Link to="/portfolios/$portfolioId" params={{ portfolioId: id }} className={`${styles.detailRow} ${styles.portfolioRow}`}>
                    <span className={styles.portfolioName}>
                      <strong>{name}</strong>
                      <small>
                        <Plural value={member.openPositionCount} one="# open position" other="# open positions" />
                        {weightPercentage != null && (
                          <>
                            {' '}
                            ·{' '}
                            <Trans comment="Portfolio share of the total dashboard value">
                              {format.toLocalePercentage(weightPercentage, 2)} weight
                            </Trans>
                          </>
                        )}
                      </small>
                      {weightPercentage != null && weightPercentage > 0 && (
                        <span className={styles.weightTrack} aria-hidden="true">
                          <span style={{ inlineSize: `${weightPercentage}%` }} />
                        </span>
                      )}
                    </span>
                    <span className={styles.detailValue}>
                      <strong
                        title={member.pricedMarketValue == null ? undefined : format.toCurrency(member.pricedMarketValue, false, currency)}>
                        {member.pricedMarketValue == null ? '—' : format.toCurrency(member.pricedMarketValue, isMobile, currency)}
                      </strong>
                      {member.valuedPositionCount !== member.openPositionCount && (
                        <small>
                          <Trans>Priced subtotal</Trans>
                        </small>
                      )}
                      {member.unrealizedReturnPercentage != null && member.openPositionCount > 0 && (
                        <small
                          data-tone={getFinanceTone(member.unrealizedReturnPercentage)}
                          title={member.oldestFxRateAt ? t`Return on open positions at latest FX` : t`Return on open positions`}>
                          {format.toLocalePercentage(member.unrealizedReturnPercentage, 2, { signDisplay: 'exceptZero' })}
                        </small>
                      )}
                    </span>
                    <IconChevronRight size={15} className={styles.rowChevron} aria-hidden="true" />
                  </Link>
                </li>
              ))}
            </ul>
          ) : (
            <p className={styles.listNote}>
              <Trans>No linked active portfolios.</Trans>
            </p>
          )}
        </section>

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
                  <button type="button" className={styles.detailRow} aria-haspopup="dialog" onClick={() => selectPosition(position.id)}>
                    <span className={styles.positionName}>
                      <TickerAvatar symbol={position.asset.symbol} size="md" />
                      <span className={styles.positionIdentity}>
                        <strong>{position.asset.symbol}</strong>
                        <small title={position.portfolio.name}>{position.asset.name}</small>
                      </span>
                    </span>
                    <span className={styles.detailValue}>
                      <strong title={format.toCurrency(marketValue, false, currency)}>
                        {format.toCurrency(marketValue, true, currency)}
                      </strong>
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
              {partial ? t`Ranking requires complete valuation.` : t`No open positions in linked portfolios.`}
            </p>
          )}
        </section>
      </div>
      <CreatePortfolioModal opened={creating} close={creation.close} />
      <PositionInspector position={position} onClose={() => selectPosition(undefined)} />
    </>
  );
}
