import { useLingui } from '@lingui/react/macro';
import { useDisclosure } from '@mantine/hooks';
import { useAuthentication } from '~/features/auth/authentication-context';
import { useThemeToggle } from '~/theme/use-theme-toggle';

export function useAccountMenu() {
  const { t } = useLingui();
  const { user, logout } = useAuthentication();
  const { colorScheme, toggleTheme } = useThemeToggle();
  const [opened, disclosure] = useDisclosure();
  const isDark = colorScheme === 'dark';

  return {
    userName: user?.name,
    displayName: user?.name || t`My account`,
    isDark,
    themeLabel: isDark ? t`Switch to light mode` : t`Switch to dark mode`,
    toggleTheme,
    signOut: () => void logout(),
    opened,
    open: disclosure.open,
    close: disclosure.close,
    setOpened: disclosure.set
  };
}

export type AccountMenuModel = ReturnType<typeof useAccountMenu>;
