import { CreateNewDashboardModal } from '~/features/dashboard';
import { TradeModal, UndoTradeModal } from '~/features/trades';

export function AuthenticatedOverlays() {
  return (
    <>
      <TradeModal />
      <UndoTradeModal />
      <CreateNewDashboardModal />
    </>
  );
}
