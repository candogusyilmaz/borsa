import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import { MemberHeaderDesktop } from './member-header.desktop';
import { MemberHeaderMobile } from './member-header.mobile';

interface MemberHeaderProps {
  pathname: string;
  onPositions: boolean;
  onDashboard: boolean;
}

export function MemberHeader({ pathname, onPositions, onDashboard }: MemberHeaderProps) {
  const isMobile = useIsMobile();
  const onPortfolio = pathname.startsWith('/portfolios/');

  if (isMobile) {
    if (onPositions || onDashboard) return null;
    return <MemberHeaderMobile onPortfolio={onPortfolio} />;
  }

  return <MemberHeaderDesktop onPortfolio={onPortfolio} onPositions={onPositions} />;
}
