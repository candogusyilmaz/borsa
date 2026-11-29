import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import { PositionInspector } from '../components/positions-view/position-inspector';
import { usePositionsPage } from '../hooks/use-positions-page';
import { PositionsPageDesktop } from './positions-page.desktop';
import { PositionsPageMobile } from './positions-page.mobile';

export function PositionsPage() {
  const isMobile = useIsMobile();
  const model = usePositionsPage();

  return (
    <>
      {isMobile ? <PositionsPageMobile model={model} /> : <PositionsPageDesktop model={model} />}
      <PositionInspector
        position={model.overlayPosition}
        onClose={model.closeOverlay}
        weight={model.overlayPosition && model.weights.get(model.overlayPosition.id)}
        market
      />
    </>
  );
}
