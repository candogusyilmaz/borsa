import { Trans, useLingui } from '@lingui/react/macro';
import clsx from 'clsx';
import { useState } from 'react';
import { BrandLogo } from '~/shared/components/brand-logo';
import { ThemeToggle } from '~/shared/components/theme-toggle';
import { useFormat } from '~/shared/format/use-format';
import { LanguageSelect } from '~/shared/i18n/language-select';
import { DashboardStep } from '../components/dashboard-step';
import { DEFAULT_PORTFOLIO_COLOR, PortfolioStep } from '../components/portfolio-step';
import type { OnboardingRequest } from '../types';
import styles from './onboarding.module.css';

export function OnboardingPage() {
  const { t } = useLingui();
  const format = useFormat();
  const [step, setStep] = useState(1);
  const totalSteps = 2;
  const completion = format.toLocalePercentage((step / totalSteps) * 100, 0);

  const [onboardingRequest, setOnboardingRequest] = useState<OnboardingRequest>({
    portfolio: {
      name: '',
      currency: 'USD',
      color: DEFAULT_PORTFOLIO_COLOR
    },
    dashboard: {
      name: '',
      currency: 'USD'
    }
  });

  const nextStep = () => setStep((prev) => Math.min(prev + 1, totalSteps));
  const prevStep = () => setStep((prev) => Math.max(prev - 1, 1));

  const renderStep = () => {
    switch (step) {
      case 1:
        return <PortfolioStep onboardingRequest={onboardingRequest} setOnboardingRequest={setOnboardingRequest} onNext={nextStep} />;
      case 2:
        return <DashboardStep onboardingRequest={onboardingRequest} setOnboardingRequest={setOnboardingRequest} onBack={prevStep} />;
      default:
        return null;
    }
  };

  return (
    <div className={styles.page}>
      <a href="#main-content" className={styles.skipLink}>
        <Trans>Skip to main content</Trans>
      </a>

      <header className={styles.topBar}>
        <div className={styles.preferences}>
          <LanguageSelect />
          <ThemeToggle />
        </div>
      </header>

      <main id="main-content" tabIndex={-1} className={styles.container}>
        <div className={clsx(styles.card, 'app-page-enter')}>
          <div className={styles.header}>
            <div className={styles.headerMain}>
              <BrandLogo />
              <div className={styles.stepMeta}>
                <span className={styles.stepLabel}>
                  <Trans>
                    Step {step} of {totalSteps}
                  </Trans>
                </span>
                <div className={styles.stepPercentage}>
                  <Trans>{completion} complete</Trans>
                </div>
              </div>
            </div>

            <div
              className={styles.progressContainer}
              role="progressbar"
              aria-label={t`Setup progress`}
              aria-valuemin={1}
              aria-valuemax={totalSteps}
              aria-valuenow={step}>
              <div className={styles.progressFill} style={{ width: `${(step / totalSteps) * 100}%` }} />
            </div>
          </div>

          <div className={styles.content}>{renderStep()}</div>
        </div>
      </main>
    </div>
  );
}
