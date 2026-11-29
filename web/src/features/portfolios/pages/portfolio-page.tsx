import { PositionInspector } from '~/features/positions/components/positions-view/position-inspector';
import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import { usePortfolioView } from '../hooks/use-portfolio-view';
import { PortfolioPageDesktop } from './portfolio-page.desktop';
import { PortfolioPageMobile } from './portfolio-page.mobile';

export function PortfolioPage({ portfolioId }: { portfolioId: string }) {
  return <PortfolioContent key={portfolioId} portfolioId={portfolioId} />;
}

function PortfolioContent({ portfolioId }: { portfolioId: string }) {
  const isMobile = useIsMobile();
  const model = usePortfolioView(portfolioId);

  return (
    <>
      {isMobile ? <PortfolioPageMobile model={model} /> : <PortfolioPageDesktop model={model} />}
      <PositionInspector position={model.selectedPosition} onClose={model.closePosition} weight={model.selectedWeight} />
    </>
  );
}
