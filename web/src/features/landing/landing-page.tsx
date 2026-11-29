import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import { LandingPageDesktop } from './landing-page.desktop';
import { LandingPageMobile } from './landing-page.mobile';
import { useLandingView } from './use-landing-view';

export function LandingPage() {
  const isMobile = useIsMobile();
  const model = useLandingView();

  return isMobile ? <LandingPageMobile model={model} /> : <LandingPageDesktop model={model} />;
}
