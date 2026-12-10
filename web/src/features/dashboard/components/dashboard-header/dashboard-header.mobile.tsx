import clsx from 'clsx';
import { AccountMenu } from '~/app/shell/account-menu/account-menu';
import type { DashboardModel } from '../../hooks/use-dashboard-view';
import mobileStyles from './dashboard-header.mobile.module.css';
import styles from './dashboard-header.module.css';
import { DashboardOptions } from './dashboard-options';
import { DashboardSelectorMobile } from './dashboard-selector';

interface DashboardHeaderMobileProps {
  model: DashboardModel;
  pickerOpened: boolean;
  picker: { open: () => void; close: () => void; set: (value: boolean) => void };
  canDelete: boolean;
  onRequestDelete: () => void;
}

export function DashboardHeaderMobile({ model, pickerOpened, picker, canDelete, onRequestDelete }: DashboardHeaderMobileProps) {
  return (
    <header className={clsx(styles.header, mobileStyles.header)}>
      <div className={clsx(styles.context, mobileStyles.context)}>
        <DashboardSelectorMobile model={model} opened={pickerOpened} picker={picker} />
        {canDelete && <DashboardOptions onRequestDelete={onRequestDelete} />}
      </div>
      <AccountMenu />
    </header>
  );
}
