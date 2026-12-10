import { Trans } from '@lingui/react/macro';
import { useFormat } from '~/shared/format/use-format';
import type { DashboardModel } from '../../hooks/use-dashboard-view';
import desktopStyles from './dashboard-header.desktop.module.css';
import styles from './dashboard-header.module.css';
import { DashboardOptions } from './dashboard-options';
import { DashboardSelectorDesktop } from './dashboard-selector';

interface DashboardHeaderDesktopProps {
  model: DashboardModel;
  pickerOpened: boolean;
  picker: { open: () => void; close: () => void; set: (value: boolean) => void };
  canDelete: boolean;
  onRequestDelete: () => void;
}

export function DashboardHeaderDesktop({ model, pickerOpened, picker, canDelete, onRequestDelete }: DashboardHeaderDesktopProps) {
  const oldestQuoteAt = model.dashboard.data?.valuation.oldestQuoteAt;

  return (
    <header className={styles.header}>
      <div className={styles.context}>
        <DashboardSelectorDesktop model={model} opened={pickerOpened} picker={picker} />
        {canDelete && <DashboardOptions onRequestDelete={onRequestDelete} />}
      </div>
      {oldestQuoteAt && <MarketStatus quoteAt={oldestQuoteAt} />}
    </header>
  );
}

function MarketStatus({ quoteAt }: { quoteAt: string }) {
  const format = useFormat();

  return (
    <p className={desktopStyles.market}>
      <Trans>
        Oldest included quote · <time dateTime={quoteAt}>{format.toShortDateTime(new Date(quoteAt))}</time>
      </Trans>
    </p>
  );
}
