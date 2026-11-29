import { Trans, useLingui } from '@lingui/react/macro';
import clsx from 'clsx';
import { getPositionHighlightProps } from '~/features/positions/position-presentation';
import { TickerAvatar } from '~/shared/components/ticker-avatar/ticker-avatar';
import {
  PositionPriceChange,
  PositionQuantity,
  PositionQuoteValue,
  PositionReturn,
  type PositionRowsProps,
  PositionWeight
} from './position-cells';
import cellStyles from './position-cells.module.css';
import styles from './position-table.module.css';

export function PositionTable({ positions, select, showPortfolio, allocations, highlight, market }: PositionRowsProps) {
  const { t } = useLingui();
  const hasPortfolioColumn = showPortfolio && !market;

  return (
    <table
      className={clsx(styles.table, market && styles.marketTable)}
      data-portfolios={hasPortfolioColumn || undefined}
      aria-label={t`Active positions`}>
      <colgroup>
        <col className={styles.assetColumn} />
        {hasPortfolioColumn && <col className={styles.portfolioColumn} />}
        <col className={styles.quantityColumn} />
        <col className={styles.priceColumn} />
        <col className={styles.valueColumn} />
        <col className={styles.returnColumn} />
      </colgroup>
      <thead>
        <tr>
          <th scope="col">
            <Trans>Asset</Trans>
          </th>
          {hasPortfolioColumn && (
            <th scope="col">
              <Trans>Portfolio</Trans>
            </th>
          )}
          <th scope="col">
            {market ? (
              <Trans comment="Positions table column for quantity held and average cost">Holding</Trans>
            ) : (
              <Trans>Qty / Cost</Trans>
            )}
          </th>
          <th scope="col">
            <Trans comment="Unit price of a financial asset">Price</Trans>
          </th>
          <th scope="col">
            {market ? <Trans comment="Positions table column for current market value">Value</Trans> : <Trans>Total Value</Trans>}
          </th>
          <th scope="col">
            <Trans comment="Gain or loss on assets still held, relative to remaining cost basis">Unrealized P&L</Trans>
          </th>
        </tr>
      </thead>
      <tbody>
        {positions.map((position) => {
          const { quote, marketValue } = position;
          const price = quote?.price;
          const marketChangePercentage = quote?.marketChangePercentage;
          const allocation = allocations?.get(position.id);
          const weight = market ? market.weights.get(position.id) : allocation?.weight;
          const isSelected = market?.selectedId === position.id;
          return (
            <tr key={position.id} data-selected={isSelected || undefined} {...getPositionHighlightProps(position.id, highlight)}>
              <th scope="row">
                <div className={clsx(cellStyles.symbolIdentity, market && cellStyles.marketIdentity)}>
                  <TickerAvatar symbol={position.asset.symbol} size="md" />
                  <div>
                    <div className={cellStyles.symbolLabel}>
                      <button
                        type="button"
                        className={styles.rowTrigger}
                        aria-haspopup={market?.inlineDetails ? undefined : 'dialog'}
                        aria-expanded={market?.inlineDetails ? isSelected : undefined}
                        onClick={() => select(position)}>
                        {position.asset.symbol}
                      </button>
                      {allocation && <span className={cellStyles.dot} data-asset-color={allocation.colorIndex} aria-hidden="true" />}
                      {market && showPortfolio && <small className={cellStyles.portfolioName}>{position.portfolio.name}</small>}
                    </div>
                    <small className={styles.assetName}>{position.asset.name}</small>
                  </div>
                </div>
              </th>
              {hasPortfolioColumn && <td>{position.portfolio.name}</td>}
              <td>
                <PositionQuantity position={position} market={!!market} />
              </td>
              <td>
                <PositionQuoteValue value={price} position={position} market={!!market} />
                {!market && marketChangePercentage != null && (
                  <PositionPriceChange percentage={marketChangePercentage} position={position} />
                )}
              </td>
              <td>
                <strong>
                  <PositionQuoteValue value={marketValue} position={position} market={!!market} />
                </strong>
                {weight != null && (!market || weight >= 0.1) && <PositionWeight weight={weight} compact={!!market} />}
              </td>
              <td>
                <PositionReturn position={position} market={!!market} />
              </td>
            </tr>
          );
        })}
      </tbody>
    </table>
  );
}
