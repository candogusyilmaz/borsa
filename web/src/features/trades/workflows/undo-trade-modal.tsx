import { useLingui } from '@lingui/react/macro';
import { useState } from 'react';
import { create } from 'zustand';
import type { components } from '~/api/schema';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import { UndoTradeForm } from './undo-trade-form';

type Trade = components['schemas']['TradeResponse'];

interface UndoTradeModalState {
  opened: boolean;
  sessionId: number;
  trade: Trade | null;
  open: (trade: Trade) => void;
  close: () => void;
}

export const useUndoTradeModalStore = create<UndoTradeModalState>((set) => ({
  opened: false,
  sessionId: 0,
  trade: null,
  open: (trade) => set((state) => ({ opened: true, sessionId: state.sessionId + 1, trade })),
  close: () => set({ opened: false })
}));

export function UndoTradeModal() {
  const { t } = useLingui();
  const { opened, sessionId, close, trade } = useUndoTradeModalStore();
  const [isPending, setIsPending] = useState(false);

  function handleClose() {
    if (isPending) return;
    close();
  }

  return (
    <ResponsiveOverlay
      opened={opened}
      onClose={handleClose}
      closeOnClickOutside={!isPending}
      closeOnEscape={!isPending}
      title={t`Undo trade`}>
      {trade && <UndoTradeForm key={`${trade.id}-${sessionId}`} trade={trade} onClose={handleClose} onPendingChange={setIsPending} />}
    </ResponsiveOverlay>
  );
}
