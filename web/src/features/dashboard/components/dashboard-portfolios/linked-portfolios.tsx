import { Plural, Trans, useLingui } from '@lingui/react/macro';
import { IconChevronRight, IconPlus } from '@tabler/icons-react';
import { Link } from '@tanstack/react-router';
import clsx from 'clsx';
import type { components } from '~/api/schema';
import { getFinanceTone } from '~/shared/format/finance-tone';
import { useFormat } from '~/shared/format/use-format';
import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import { useFxReferenceLabel } from '../../hooks/use-fx-reference-label';
import styles from './dashboard-portfolios.module.css';

type DashboardView = components['schemas']['DashboardView'];

interface LinkedPortfoliosProps {
  linkedPortfolios: DashboardView['linkedPortfolios'];
  currency: string;
  canCreatePortfolio: boolean;
  onCreatePortfolio: () => void;
}

export function LinkedPortfolios({ linkedPortfolios, currency, canCreatePortfolio, onCreatePortfolio }: LinkedPortfoliosProps) {
  const { t } = useLingui();
  const format = useFormat();
  const formatFxReference = useFxReferenceLabel();
  const isMobile = useIsMobile();

  return (
    <section aria-labelledby="dashboard-portfolios-title">
      <div className={styles.sectionHeading}>
        <div>
          <h2 id="dashboard-portfolios-title">
            <Trans>Linked portfolios</Trans>
          </h2>
          <small>{format.number(linkedPortfolios.length)}</small>
        </div>
        {canCreatePortfolio && (
          <button type="button" className={styles.sectionLink} aria-label={t`New portfolio`} onClick={onCreatePortfolio}>
            <IconPlus size={13} aria-hidden="true" />
            {isMobile ? <Trans comment="Short label for the button to create a portfolio">New</Trans> : <Trans>New portfolio</Trans>}
          </button>
        )}
      </div>
      {linkedPortfolios.length ? (
        <ul className={styles.detailList}>
          {linkedPortfolios.map(({ id, name, valuation: member, weightPercentage }) => (
            <li key={id}>
              <Link to="/portfolios/$portfolioId" params={{ portfolioId: id }} className={clsx(styles.detailRow, styles.portfolioRow)}>
                <span>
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
                    {member.pricedMarketValue == null ? (
                      <span role="img" aria-label={t`Unavailable`}>
                        —
                      </span>
                    ) : (
                      format.toCurrency(member.pricedMarketValue, isMobile, currency)
                    )}
                  </strong>
                  {member.valuedPositionCount > 0 && member.valuedPositionCount !== member.openPositionCount && (
                    <small>
                      <Trans>Priced subtotal</Trans>
                    </small>
                  )}
                  {member.unrealizedReturnPercentage != null && member.openPositionCount > 0 && (
                    <small
                      data-tone={getFinanceTone(member.unrealizedReturnPercentage)}
                      title={formatFxReference(member) ?? t`Return on open positions`}>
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
  );
}
