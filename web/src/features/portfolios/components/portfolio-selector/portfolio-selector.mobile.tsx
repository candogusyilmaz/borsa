import { Trans, useLingui } from '@lingui/react/macro';
import { Button } from '@mantine/core';
import { IconPlus } from '@tabler/icons-react';
import { Link } from '@tanstack/react-router';
import type { ReactNode } from 'react';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import styles from './portfolio-selector.module.css';
import { PortfolioChoiceLabel, PortfolioSelectorStatus } from './portfolio-selector-shared';
import type { PortfolioSelectorModel } from './use-portfolio-selector';

interface PortfolioSelectorVariantProps {
  model: PortfolioSelectorModel;
  children: ReactNode;
  className?: string;
  active?: boolean;
}

export function PortfolioSelectorMobile({ model, children, className, active }: PortfolioSelectorVariantProps) {
  const { t } = useLingui();

  return (
    <>
      <button
        type="button"
        className={className}
        data-active={active || undefined}
        aria-current={active ? 'page' : undefined}
        onClick={model.picker.open}
        aria-expanded={model.opened}
        aria-haspopup="dialog">
        {children}
      </button>
      <ResponsiveOverlay opened={model.opened} onClose={model.picker.close} title={t`Portfolios`}>
        <PortfolioSelectorStatus
          pending={model.isPending}
          error={model.isError}
          empty={model.isEmpty}
          isFetching={model.isFetching}
          onRetry={() => void model.refetch()}
        />
        {(model.choices?.length ?? 0) > 0 && (
          <ul className={styles.choices}>
            {model.choices?.map(({ id, name }) => (
              <li key={id}>
                <Link to="/portfolios/$portfolioId" params={{ portfolioId: id }} className={styles.choice} onClick={model.picker.close}>
                  <PortfolioChoiceLabel name={name} selected={id === model.portfolioId} />
                </Link>
              </li>
            ))}
          </ul>
        )}
        <Button variant="default" fullWidth leftSection={<IconPlus size={16} aria-hidden="true" />} onClick={model.createPortfolio}>
          <Trans>Create portfolio</Trans>
        </Button>
      </ResponsiveOverlay>
    </>
  );
}
