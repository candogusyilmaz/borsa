import { useLingui } from '@lingui/react/macro';
import { ActionIcon, Tooltip } from '@mantine/core';
import { IconArrowBackUp } from '@tabler/icons-react';
import { useUndoTradeModalStore } from '~/features/trades/workflows/undo-trade-modal';
import type { TradeRow } from './use-trades-list';

export function TradeUndoButton({
  trade,
  className,
  size = 32,
  iconSize = 17,
  onUndo
}: {
  trade: TradeRow;
  className?: string;
  size?: number;
  iconSize?: number;
  onUndo?: () => void;
}) {
  const { t } = useLingui();
  const openUndo = useUndoTradeModalStore((state) => state.open);
  const { type, position } = trade;
  const { assetSymbol: symbol } = position;

  return (
    <Tooltip label={t`Undo trade`}>
      <ActionIcon
        className={className}
        size={size}
        aria-label={type === 'BUY' ? t`Undo ${symbol} purchase` : t`Undo ${symbol} sale`}
        onClick={() => {
          onUndo?.();
          openUndo(trade);
        }}>
        <IconArrowBackUp size={iconSize} aria-hidden="true" />
      </ActionIcon>
    </Tooltip>
  );
}
