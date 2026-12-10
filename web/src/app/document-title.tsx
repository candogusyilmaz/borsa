import { useLingui } from '@lingui/react/macro';
import { useLocation } from '@tanstack/react-router';
import { useEffect } from 'react';

export function DocumentTitle() {
  const { t } = useLingui();
  const pathname = useLocation({ select: (location) => location.pathname });
  const normalizedPathname = pathname.length > 1 ? pathname.replace(/\/+$/, '') : pathname;
  const labels: Record<string, string | undefined> = {
    '/login': t`Sign in`,
    '/register': t`Create account`,
    '/terms': t`Terms of Service`,
    '/privacy': t`Privacy Policy`,
    '/onboarding': t`Set up your account`,
    '/dashboard': t`Dashboard`,
    '/positions': t`Positions`,
    '/trades': t`Trades`
  };
  const label = normalizedPathname.startsWith('/portfolios/') ? t`Portfolio` : labels[normalizedPathname];

  useEffect(() => {
    document.title = label ? `${label} · Canverse` : 'Canverse';
  }, [label]);

  return null;
}
