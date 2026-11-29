import { useMediaQuery } from '@mantine/hooks';
import { useState } from 'react';
import { INLINE_INSPECTOR_BREAKPOINT, MOBILE_BREAKPOINT } from '~/theme/tokens';

const MOBILE_MEDIA_QUERY = `(max-width: ${MOBILE_BREAKPOINT})`;
const INLINE_INSPECTOR_MEDIA_QUERY = `(min-width: ${INLINE_INSPECTOR_BREAKPOINT})`;

export function isMobileViewport(): boolean {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return false;
  return window.matchMedia(MOBILE_MEDIA_QUERY).matches;
}

export function useIsMobile(): boolean {
  return useMediaQuery(MOBILE_MEDIA_QUERY, false, { getInitialValueInEffect: false });
}

export function useInlineInspector(): boolean {
  return useMediaQuery(INLINE_INSPECTOR_MEDIA_QUERY, false, { getInitialValueInEffect: false });
}

export function useLockedIsMobile(opened: boolean): boolean {
  const isMobile = useIsMobile();
  const [mobileAtOpen, setMobileAtOpen] = useState<boolean>();

  if (opened && mobileAtOpen === undefined) setMobileAtOpen(isMobile);
  if (!opened && mobileAtOpen !== undefined) setMobileAtOpen(undefined);

  return mobileAtOpen ?? isMobile;
}
