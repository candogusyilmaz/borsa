import { Trans, useLingui } from '@lingui/react/macro';
import { Link } from '@tanstack/react-router';
import clsx from 'clsx';
import { PortfolioSelector } from '~/features/portfolios';
import { AddTradeButton } from '~/features/trades/components/add-trade-button/add-trade-button';
import { BrandLogo } from '~/shared/components/brand-logo';
import { AccountMenu } from '../account-menu/account-menu';
import desktopStyles from './member-header.desktop.module.css';
import styles from './member-header.module.css';

export function MemberHeaderDesktop({ onPortfolio, onPositions }: { onPortfolio: boolean; onPositions: boolean }) {
  const { t } = useLingui();

  return (
    <header className={clsx(styles.header, desktopStyles.header)}>
      <div className={styles.headerInner}>
        <Link to="/dashboard" className={desktopStyles.brand} aria-label={t`Canverse dashboard`}>
          <BrandLogo variant="member" />
        </Link>
        <nav className={desktopStyles.links} aria-label={t`Main navigation`}>
          <Link to="/dashboard" className={desktopStyles.navLink}>
            <Trans>Dashboard</Trans>
          </Link>
          <PortfolioSelector className={desktopStyles.navLink} active={onPortfolio}>
            <Trans>Portfolios</Trans>
          </PortfolioSelector>
          <Link to="/positions" className={desktopStyles.navLink}>
            <Trans>Positions</Trans>
          </Link>
          <Link to="/trades" className={desktopStyles.navLink}>
            <Trans>Trades</Trans>
          </Link>
        </nav>
        <div className={styles.actions}>
          {!onPositions && <AddTradeButton className={desktopStyles.addTrade} />}
          <AccountMenu />
        </div>
      </div>
    </header>
  );
}
