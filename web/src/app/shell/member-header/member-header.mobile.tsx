import { useLingui } from '@lingui/react/macro';
import clsx from 'clsx';
import { AddTradeButton } from '~/features/trades/components/add-trade-button/add-trade-button';
import { AccountMenu } from '../account-menu/account-menu';
import mobileStyles from './member-header.mobile.module.css';
import styles from './member-header.module.css';

export function MemberHeaderMobile({ onPortfolio }: { onPortfolio: boolean }) {
  const { t } = useLingui();

  return (
    <header className={clsx(styles.header, mobileStyles.header)}>
      <div className={clsx(styles.headerInner, mobileStyles.headerInner)}>
        <span className={mobileStyles.title}>{onPortfolio ? t`Portfolios` : t`Trades`}</span>
        <div className={styles.actions}>
          <AddTradeButton compact />
          <AccountMenu />
        </div>
      </div>
    </header>
  );
}
