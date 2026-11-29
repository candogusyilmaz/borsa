import type { ReactNode } from 'react';
import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import { CreatePortfolioModal } from '../../workflows/create-portfolio-button';
import { PortfolioSelectorDesktop } from './portfolio-selector.desktop';
import { PortfolioSelectorMobile } from './portfolio-selector.mobile';
import { usePortfolioSelector } from './use-portfolio-selector';

interface PortfolioSelectorProps {
  children: ReactNode;
  className?: string;
  active?: boolean;
}

export function PortfolioSelector({ children, className, active }: PortfolioSelectorProps) {
  const isMobile = useIsMobile();
  const model = usePortfolioSelector();

  return (
    <>
      {isMobile ? (
        <PortfolioSelectorMobile model={model} className={className} active={active}>
          {children}
        </PortfolioSelectorMobile>
      ) : (
        <PortfolioSelectorDesktop model={model} className={className} active={active}>
          {children}
        </PortfolioSelectorDesktop>
      )}
      <CreatePortfolioModal opened={model.creating} close={model.creation.close} />
    </>
  );
}
