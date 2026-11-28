import { CreateNewDashboardModal } from '~/features/dashboard';
import { TransactionModal, UndoTradeModal } from '~/features/trades';

export function AuthenticatedOverlays() {
  return (
    <>
      <TransactionModal />
      <UndoTradeModal />
      <CreateNewDashboardModal />
    </>
  );
}
