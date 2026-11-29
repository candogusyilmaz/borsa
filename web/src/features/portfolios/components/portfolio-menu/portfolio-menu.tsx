import { useDisclosure } from '@mantine/hooks';
import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import { ArchivePortfolioModal } from '../archive-portfolio/archive-portfolio';
import { PortfolioMenuDesktop } from './portfolio-menu.desktop';
import { PortfolioMenuMobile } from './portfolio-menu.mobile';

export function PortfolioMenu({ portfolioId }: { portfolioId: string }) {
  const isMobile = useIsMobile();
  const [archiveOpened, archive] = useDisclosure();
  const [menuOpened, menu] = useDisclosure();

  return (
    <>
      {isMobile ? (
        <PortfolioMenuMobile opened={menuOpened} onOpen={menu.open} onClose={menu.close} onArchive={archive.open} />
      ) : (
        <PortfolioMenuDesktop opened={menuOpened} onChange={menu.set} onArchive={archive.open} />
      )}
      <ArchivePortfolioModal opened={archiveOpened} close={archive.close} portfolioId={portfolioId} />
    </>
  );
}
