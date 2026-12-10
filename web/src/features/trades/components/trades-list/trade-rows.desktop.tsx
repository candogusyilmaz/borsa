import { Trans, useLingui } from '@lingui/react/macro';
import clsx from 'clsx';
import { FinanceBadge } from '~/shared/components/finance-badge/finance-badge';
import { useFormat } from '~/shared/format/use-format';
import { TradeBadge } from './trade-details';
import { formatTradeRow } from './trade-row-presentation';
import desktopStyles from './trade-rows.desktop.module.css';
import styles from './trade-rows.module.css';
import { TradeUndoButton } from './trade-undo-button';
import type { TradeRow } from './use-trades-list';

interface TradeRowsVariantProps {
  trades: TradeRow[];
  showPortfolio?: boolean;
  onOpen?: (trade: TradeRow) => void;
}

export function TradeRowsDesktop({ trades, showPortfolio, onOpen }: TradeRowsVariantProps) {
  const { t } = useLingui();
  const format = useFormat();

  return (
    <ol className={styles.rows}>
      {trades.map((trade) => {
        const { symbol, quantity, unitPrice, ...row } = formatTradeRow(trade, format);

        return (
          <li key={trade.id} className={clsx(styles.row, desktopStyles.row)} data-interactive={!!onOpen || undefined}>
            <span className={desktopStyles.tradeDot} data-type={row.type} data-tone={row.tone} aria-hidden="true" />
            <div className={styles.rowIdentity}>
              {onOpen ? (
                <button
                  type="button"
                  className={styles.rowTrigger}
                  aria-label={`${t`Trade details for ${symbol}`}, ${row.formattedDate}`}
                  aria-haspopup="dialog"
                  onClick={() => onOpen(trade)}>
                  {symbol}
                </button>
              ) : (
                <strong>{symbol}</strong>
              )}
              <TradeBadge type={row.type} />
            </div>
            <div className={styles.timestamp}>
              <time dateTime={row.executedAt}>{row.formattedDate}</time>
              {showPortfolio && <small>{row.portfolioName}</small>}
            </div>
            <div className={styles.execution}>
              <span>
                <Trans>{quantity} units</Trans>
              </span>
              <small>
                <Trans comment="The unit price paid or received for the trade">@ {unitPrice}</Trans>
              </small>
            </div>
            <div className={styles.amount}>
              <strong title={row.exactTotal}>{row.compactTotal}</strong>
              {(row.realized != null || row.percentage != null) && (
                <FinanceBadge as="small" variant="text" tone={row.tone}>
                  {row.realized == null ? row.percentage : `${row.realized}${row.percentage ? ` (${row.percentage})` : ''}`}
                </FinanceBadge>
              )}
              {row.hasDistinctExactTotal && <small>{row.exactTotal}</small>}
            </div>
            {trade.latestRecorded && <TradeUndoButton trade={trade} className={styles.undo} />}
          </li>
        );
      })}
    </ol>
  );
}
