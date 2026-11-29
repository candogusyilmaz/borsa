import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import { AccountMenuDesktop } from './account-menu.desktop';
import { AccountMenuMobile } from './account-menu.mobile';
import { useAccountMenu } from './use-account-menu';

export function AccountMenu() {
  const isMobile = useIsMobile();
  const model = useAccountMenu();

  return isMobile ? <AccountMenuMobile model={model} /> : <AccountMenuDesktop model={model} />;
}
