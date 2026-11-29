import { useState } from 'react';
import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import { TradeRowsState } from './trade-controls';
import { TradeDetails } from './trade-details';
import { TradeRowsDesktop } from './trade-rows.desktop';
import { TradeRowsMobile } from './trade-rows.mobile';
import type { TradeRow, TradesListModel } from './use-trades-list';

export function TradeRows({ model, showPortfolio, details }: { model: TradesListModel; showPortfolio?: boolean; details?: boolean }) {
  const isMobile = useIsMobile();
  const [selection, setSelection] = useState<{ id: string; opened: boolean }>();
  const selected = details ? model.visible.find(({ id }) => id === selection?.id) : undefined;
  const openTrade = details ? (trade: TradeRow) => setSelection({ id: trade.id, opened: true }) : undefined;

  return (
    <TradeRowsState model={model}>
      {isMobile ? (
        <TradeRowsMobile trades={model.visible} showPortfolio={showPortfolio} onOpen={openTrade} />
      ) : (
        <TradeRowsDesktop trades={model.visible} showPortfolio={showPortfolio} onOpen={openTrade} />
      )}
      {details && (
        <TradeDetails
          opened={!!selection?.opened}
          trade={selected}
          onClose={() => {
            if (selection) setSelection({ ...selection, opened: false });
          }}
        />
      )}
    </TradeRowsState>
  );
}
