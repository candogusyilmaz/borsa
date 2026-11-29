import { useLingui } from '@lingui/react/macro';
import { create } from 'zustand';
import type { components } from '~/api/schema';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import { UndoTradeForm } from './undo-trade-form';

type Trade = components['schemas']['TradeResponse'];

interface UndoTradeModalState {
  opened: boolean;
  trade: Trade | null;
  open: (trade: Trade) => void;
  close: () => void;
}

export const useUndoTradeModalStore = create<UndoTradeModalState>((set) => ({
  opened: false,
  trade: null,
  open: (trade) => set({ opened: true, trade }),
  close: () => set({ opened: false })
}));

export function UndoTradeModal() {
  const { t } = useLingui();
  const { opened, close, trade } = useUndoTradeModalStore();
  return (
    <ResponsiveOverlay opened={opened} onClose={close} title={t`Undo trade`}>
      {trade && <UndoTradeForm key={trade.id} trade={trade} onClose={close} />}
    </ResponsiveOverlay>
  );
}
