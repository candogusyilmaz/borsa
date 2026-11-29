import { IconChevronRight } from '@tabler/icons-react';
import clsx from 'clsx';
import { getPositionHighlightProps } from '~/features/positions/position-presentation';
import { TickerAvatar } from '~/shared/components/ticker-avatar/ticker-avatar';
import { PositionQuantity, PositionQuoteValue, PositionReturn, type PositionRowsProps } from './position-cells';
import cellStyles from './position-cells.module.css';
import styles from './position-list.module.css';

export function PositionList({ positions, select, showPortfolio, allocations, highlight, market }: PositionRowsProps) {
  return (
    <ul className={clsx(styles.list, market && styles.marketList)}>
      {positions.map((position) => {
        const allocation = allocations?.get(position.id);
        return (
          <li key={position.id}>
            <button
              type="button"
              className={styles.row}
              aria-haspopup="dialog"
              onClick={() => select(position)}
              {...getPositionHighlightProps(position.id, highlight)}>
              <span className={clsx(cellStyles.symbolIdentity, styles.identity, market && cellStyles.marketIdentity)}>
                <TickerAvatar symbol={position.asset.symbol} size="md" />
                <span>
                  <span className={clsx(cellStyles.symbolLabel, styles.symbolLabel)}>
                    <strong>{position.asset.symbol}</strong>
                    {market && showPortfolio && <small className={cellStyles.portfolioName}>{position.portfolio.name}</small>}
                    {allocation && <span className={cellStyles.dot} data-asset-color={allocation.colorIndex} aria-hidden="true" />}
                  </span>
                  <PositionQuantity position={position} compact market={!!market} />
                  {!market && showPortfolio && <small>{position.portfolio.name}</small>}
                </span>
              </span>
              <span className={styles.values}>
                <span className={styles.end}>
                  <strong>
                    <PositionQuoteValue value={position.marketValue} position={position} market={!!market} />
                  </strong>
                  <PositionReturn position={position} compact market={!!market} />
                </span>
                <IconChevronRight size={16} aria-hidden="true" />
              </span>
            </button>
          </li>
        );
      })}
    </ul>
  );
}
