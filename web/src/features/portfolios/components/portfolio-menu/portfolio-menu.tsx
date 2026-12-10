import { useDisclosure } from '@mantine/hooks';
import { useLockedIsMobile } from '~/shared/hooks/use-is-mobile';
import { ArchivePortfolioModal } from '../archive-portfolio/archive-portfolio';
import { PortfolioMenuDesktop } from './portfolio-menu.desktop';
import { PortfolioMenuMobile } from './portfolio-menu.mobile';

export function PortfolioMenu({
  portfolioId,
  portfolioName,
  disabled = false
}: {
  portfolioId: string;
  portfolioName?: string;
  disabled?: boolean;
}) {
  const [archiveOpened, archive] = useDisclosure();
  const [menuOpened, menu] = useDisclosure();
  const isMobile = useLockedIsMobile(menuOpened);

  return (
    <>
      {isMobile ? (
        <PortfolioMenuMobile opened={menuOpened} disabled={disabled} onOpen={menu.open} onClose={menu.close} onArchive={archive.open} />
      ) : (
        <PortfolioMenuDesktop opened={menuOpened} disabled={disabled} onChange={menu.set} onArchive={archive.open} />
      )}
      <ArchivePortfolioModal opened={archiveOpened} close={archive.close} portfolioId={portfolioId} portfolioName={portfolioName} />
    </>
  );
}
