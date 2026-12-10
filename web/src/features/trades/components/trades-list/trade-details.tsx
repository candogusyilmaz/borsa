import { Trans, useLingui } from '@lingui/react/macro';
import { Button, VisuallyHidden } from '@mantine/core';
import { IconArrowBackUp } from '@tabler/icons-react';
import { useUndoTradeModalStore } from '~/features/trades/workflows/undo-trade-modal';
import { FinanceBadge } from '~/shared/components/finance-badge/finance-badge';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import { getFinanceTone } from '~/shared/format/finance-tone';
import { useFormat } from '~/shared/format/use-format';
import styles from './trade-details.module.css';
import type { TradeRow } from './use-trades-list';

export function TradeBadge({ type }: { type: TradeRow['type'] }) {
  return (
    <span className={styles.tradeBadge} data-type={type}>
      {type === 'BUY' ? (
        <Trans comment="Short label on a purchase trade badge">BUY</Trans>
      ) : (
        <Trans comment="Short label on a sale trade badge">SELL</Trans>
      )}
    </span>
  );
}

export function TradeDetails({ trade, opened, onClose }: { trade?: TradeRow; opened: boolean; onClose: () => void }) {
  const { t } = useLingui();

  return (
    <ResponsiveOverlay
      opened={opened && !!trade}
      onClose={onClose}
      title={
        trade ? (
          <span className={styles.detailTitle}>
            <VisuallyHidden>
              <Trans>Trade details</Trans>{' '}
            </VisuallyHidden>
            <strong>{trade.position.assetSymbol}</strong> <TradeBadge type={trade.type} />
          </span>
        ) : (
          t`Trade details`
        )
      }
      desktop="drawer"
      size="24rem"
      drawerClassNames={{
        content: styles.detailPanel,
        header: styles.detailHeader,
        close: styles.detailClose,
        body: styles.detailBody,
        overlay: styles.detailOverlay
      }}
      sheetClassNames={{
        content: styles.detailSheetPanel,
        header: styles.detailSheetHeader
      }}>
      {trade && <TradeMetrics trade={trade} onClose={onClose} />}
    </ResponsiveOverlay>
  );
}

function TradeMetrics({ trade, onClose }: { trade: TradeRow; onClose: () => void }) {
  const { t } = useLingui();
  const format = useFormat();
  const openUndo = useUndoTradeModalStore((state) => state.open);
  const { type, executedAt, price, quantity: units, grossAmount, realizedProfit, realizedReturnPercentage, position } = trade;
  const { currencyCode } = position;
  const money = (amount: number) => format.toCurrency(amount, false, currencyCode);
  const quantity = format.number(units, { maximumFractionDigits: 20 });
  const rows = [
    { label: t`Portfolio`, value: position.portfolio.name },
    { label: t`Date`, value: <time dateTime={executedAt}>{format.toFullDateTime(new Date(executedAt))}</time> },
    { label: t`Quantity`, value: t`${quantity} units` },
    { label: t`Unit price`, value: money(price) },
    { label: t`Total amount`, value: <strong>{money(grossAmount)}</strong> },
    ...(trade.notes?.trim() ? [{ label: t`Note`, value: trade.notes.trim() }] : [])
  ];
  const realized = type === 'SELL' ? realizedProfit : undefined;
  const returnRate = type === 'SELL' ? realizedReturnPercentage : undefined;
  const percentage = returnRate == null ? undefined : format.toLocalePercentage(returnRate, 2, { signDisplay: 'exceptZero' });
  const signedProfit = realized == null ? undefined : format.currency(realized, { currency: currencyCode, signDisplay: 'exceptZero' });
  const direction = realized ?? returnRate ?? 0;

  return (
    <div className={styles.details}>
      <dl>
        {rows.map(({ label, value }) => (
          <div key={label}>
            <dt>{label}</dt>
            <dd>{value}</dd>
          </div>
        ))}
        {(signedProfit != null || percentage != null) && (
          <div>
            <dt>
              <Trans>Realized P&L</Trans>
            </dt>
            <dd>
              <FinanceBadge variant="text" tone={getFinanceTone(direction)}>
                {signedProfit == null ? percentage : `${signedProfit}${percentage ? ` (${percentage})` : ''}`}
              </FinanceBadge>
            </dd>
          </div>
        )}
      </dl>
      {trade.latestRecorded && (
        <Button
          variant="default"
          className={styles.detailUndo}
          leftSection={<IconArrowBackUp size={15} aria-hidden="true" />}
          onClick={() => {
            onClose();
            openUndo(trade);
          }}>
          <Trans>Undo this trade</Trans>
        </Button>
      )}
    </div>
  );
}
