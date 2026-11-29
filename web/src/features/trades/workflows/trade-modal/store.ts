import { create } from 'zustand';

export type TradeSide = 'Buy' | 'Sell';

interface TradeModalState {
  opened: boolean;
  sessionId: number;
  type: TradeSide;
  assetId?: string;
  portfolioId?: string;
  currencyCode?: string;
  open: (type: TradeSide, assetId?: string, portfolioId?: string, currencyCode?: string) => void;
  close: () => void;
}

export const useTradeModalStore = create<TradeModalState>((set) => ({
  opened: false,
  sessionId: 0,
  type: 'Buy',
  assetId: undefined,
  portfolioId: undefined,
  open: (type, assetId, portfolioId, currencyCode) =>
    set((state) => ({ opened: true, sessionId: state.sessionId + 1, type, assetId, portfolioId, currencyCode })),
  close: () => set({ opened: false })
}));
