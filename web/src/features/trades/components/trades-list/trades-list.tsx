import { PositionTradeHistory } from './position-trade-history';
import { PortfolioTradePagination, PortfolioTradeToolbar, TradePagination } from './trade-controls';
import { TradeFiltersBar } from './trade-filters';
import { TradeRows } from './trade-rows';
import styles from './trades-list.module.css';
import { type TradesListModel, type TradesScope, useTradesList } from './use-trades-list';

type ManagedTradesListProps = TradesScope & {
  onUndo?: () => void;
  headingId?: string;
};

type TradesListProps = ManagedTradesListProps & {
  model?: TradesListModel;
};

export function TradesList(props: TradesListProps) {
  if (props.model) return <TradesListContent {...props} model={props.model} />;
  return <ManagedTradesList {...props} />;
}

function ManagedTradesList(props: ManagedTradesListProps) {
  const model = useTradesList(props);
  return <TradesListContent {...props} model={model} />;
}

function TradesListContent({ portfolioId, positionId, onUndo, headingId, model }: ManagedTradesListProps & { model: TradesListModel }) {
  if (positionId) {
    return <PositionTradeHistory model={model} onUndo={onUndo} />;
  }

  if (portfolioId) {
    return (
      <div className={styles.listView}>
        <PortfolioTradeToolbar model={model} headingId={headingId} />
        <TradeRows model={model} details />
        <PortfolioTradePagination model={model} />
      </div>
    );
  }

  return (
    <div className={styles.listView}>
      <TradeFiltersBar model={model} />
      <TradeRows model={model} showPortfolio details />
      <TradePagination model={model} />
    </div>
  );
}
