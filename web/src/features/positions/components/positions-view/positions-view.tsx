import { type Position, type PositionsModel, usePositionsView } from '~/features/positions/hooks/use-positions-view';
import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import type { PositionAppearance } from './position-cells';
import { PositionInspector } from './position-inspector';
import { PositionsViewDesktop } from './positions-view.desktop';
import { PositionsViewMobile } from './positions-view.mobile';

interface PositionsViewProps extends PositionAppearance {
  portfolioId?: string;
  showPortfolio?: boolean;
  onOpenPosition?: (position: Position) => void;
  model?: PositionsModel;
}

export function PositionsView(props: PositionsViewProps) {
  if (props.model) return <PositionsViewContent {...props} model={props.model} />;
  return <ManagedPositionsView {...props} />;
}

function ManagedPositionsView(props: Omit<PositionsViewProps, 'model'>) {
  const model = usePositionsView(props.portfolioId, props.onOpenPosition);
  return <PositionsViewContent {...props} model={model} />;
}

function PositionsViewContent({
  portfolioId,
  showPortfolio,
  onOpenPosition,
  allocations,
  highlight,
  model
}: Omit<PositionsViewProps, 'model'> & { model: PositionsModel }) {
  const isMobile = useIsMobile();
  const hasPortfolio = showPortfolio ?? (portfolioId == null && model.hasMultiplePortfolios);

  return (
    <>
      {isMobile ? (
        <PositionsViewMobile model={model} showPortfolio={hasPortfolio} allocations={allocations} highlight={highlight} />
      ) : (
        <PositionsViewDesktop model={model} showPortfolio={hasPortfolio} allocations={allocations} highlight={highlight} />
      )}
      {!onOpenPosition && <PositionInspector position={model.selected} onClose={model.close} />}
    </>
  );
}
