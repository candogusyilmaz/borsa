import { useLingui } from '@lingui/react/macro';
import { useDisclosure } from '@mantine/hooks';
import { useState } from 'react';
import { useAuthentication } from '~/features/auth/authentication-context';
import { useThemeToggle } from '~/theme/use-theme-toggle';

export function useAccountMenu() {
  const { t } = useLingui();
  const { user, logout } = useAuthentication();
  const { colorScheme, toggleTheme } = useThemeToggle();
  const [opened, disclosure] = useDisclosure();
  const [isSigningOut, setIsSigningOut] = useState(false);
  const isDark = colorScheme === 'dark';

  async function signOut() {
    if (isSigningOut) return;
    setIsSigningOut(true);
    try {
      await logout();
    } finally {
      setIsSigningOut(false);
    }
  }

  return {
    userName: user?.name,
    displayName: user?.name || t`My account`,
    isDark,
    themeLabel: isDark ? t`Switch to light mode` : t`Switch to dark mode`,
    toggleTheme,
    isSigningOut,
    signOut: () => void signOut(),
    opened,
    open: disclosure.open,
    close: () => {
      if (!isSigningOut) disclosure.close();
    },
    setOpened: (next: boolean) => {
      if (!isSigningOut) disclosure.set(next);
    }
  };
}

export type AccountMenuModel = ReturnType<typeof useAccountMenu>;
