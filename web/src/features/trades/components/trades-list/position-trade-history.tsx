import { Plural, Trans } from '@lingui/react/macro';
import { useFormat } from '~/shared/format/use-format';
import styles from './position-trade-history.module.css';
import { TradeRowsState } from './trade-controls';
import { TradeUndoButton } from './trade-undo-button';
import type { TradesListModel } from './use-trades-list';

export function PositionTradeHistory({ model, onUndo }: { model: TradesListModel; onUndo?: () => void }) {
  const format = useFormat();
  const count = model.visible.length;

  return (
    <section>
      <header className={styles.historyHeader}>
        <h3>
          <Trans>Open trade history</Trans>
        </h3>
        {model.result.isSuccess && (
          <span>
            <Plural value={count} one="# record" other="# records" />
          </span>
        )}
      </header>
      <TradeRowsState model={model}>
        <ol className={styles.historyRows}>
          {model.visible.map((trade) => {
            const { executedAt, price, quantity, position, type } = trade;
            const currency = position.currencyCode;
            const units = format.number(quantity, { maximumFractionDigits: 20 });
            const unitPrice = format.toCurrency(price, false, currency);
            return (
              <li key={trade.id} className={styles.historyRow}>
                <span className={styles.historyDot} data-sale={type === 'SELL' || undefined} aria-hidden="true" />
                <div>
                  <div className={styles.historyDate}>
                    {type === 'BUY' ? (
                      <Trans comment="Trade history entry for a purchase">Purchase</Trans>
                    ) : (
                      <Trans comment="Trade history entry for a sale">Sale</Trans>
                    )}
                    {' · '}
                    <time dateTime={executedAt}>{format.toShortDate(new Date(executedAt))}</time>
                  </div>
                  <small>
                    <Trans comment="The number of units and price of one trade">
                      {units} units × {unitPrice}
                    </Trans>
                  </small>
                </div>
                <strong className={styles.historyAmount}>{format.toCurrency(trade.grossAmount, false, currency)}</strong>
                <span className={styles.historyActionSlot}>
                  {trade.latestRecorded && (
                    <TradeUndoButton trade={trade} className={styles.historyUndo} size={28} iconSize={14} onUndo={onUndo} />
                  )}
                </span>
              </li>
            );
          })}
        </ol>
      </TradeRowsState>
    </section>
  );
}
