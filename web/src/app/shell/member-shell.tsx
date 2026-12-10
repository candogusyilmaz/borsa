import { Trans } from '@lingui/react/macro';
import { useLocation } from '@tanstack/react-router';
import { type ReactNode, useLayoutEffect, useRef } from 'react';
import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import { BottomNav } from './bottom-nav';
import { MemberHeader } from './member-header/member-header';
import styles from './member-shell.module.css';

export function MemberShell({ children }: { children: ReactNode }) {
  const isMobile = useIsMobile();
  const pathname = useLocation({ select: (location) => location.pathname });
  const contentViewport = useRef<HTMLDivElement>(null);
  const previousPathname = useRef(pathname);
  const onPositions = pathname.startsWith('/positions');
  const onDashboard = pathname === '/dashboard' || pathname === '/dashboard/';

  useLayoutEffect(() => {
    if (previousPathname.current === pathname) return;

    previousPathname.current = pathname;
    contentViewport.current?.scrollTo(0, 0);
    window.scrollTo(0, 0);
  }, [pathname]);

  return (
    <div className={styles.shell} data-positions={onPositions || undefined} data-dashboard={onDashboard || undefined}>
      <a href="#main-content" className={styles.skipLink}>
        <Trans>Skip to main content</Trans>
      </a>
      <MemberHeader pathname={pathname} onPositions={onPositions} onDashboard={onDashboard} />
      <div ref={contentViewport} className={styles.contentViewport}>
        <main id="main-content" tabIndex={-1} className={styles.main}>
          <div key={pathname} className="app-page-enter">
            {children}
          </div>
        </main>
      </div>
      {isMobile && <BottomNav />}
    </div>
  );
}
