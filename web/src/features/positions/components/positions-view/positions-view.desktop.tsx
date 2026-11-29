import type { PositionsModel } from '~/features/positions/hooks/use-positions-view';
import { type PositionAppearance, PositionPagination, PositionsState, PositionsViewSearch } from './position-cells';
import { PositionTable } from './position-table';
import styles from './positions-view.module.css';

interface PositionsViewVariantProps extends PositionAppearance {
  model: PositionsModel;
  showPortfolio: boolean;
}

export function PositionsViewDesktop({ model, showPortfolio, allocations, highlight }: PositionsViewVariantProps) {
  return (
    <div className={styles.view}>
      <PositionsViewSearch model={model} className={styles.search} />
      <PositionsState model={model}>
        <PositionTable
          positions={model.positions}
          select={model.select}
          showPortfolio={showPortfolio}
          allocations={allocations}
          highlight={highlight}
        />
      </PositionsState>
      <PositionPagination model={model} />
    </div>
  );
}
