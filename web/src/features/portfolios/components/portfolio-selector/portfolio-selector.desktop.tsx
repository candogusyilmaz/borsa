import { Trans } from '@lingui/react/macro';
import { Menu } from '@mantine/core';
import { IconChevronDown, IconPlus } from '@tabler/icons-react';
import { Link } from '@tanstack/react-router';
import type { ReactNode } from 'react';
import styles from './portfolio-selector.module.css';
import { PortfolioChoiceLabel, PortfolioSelectorStatus } from './portfolio-selector-shared';
import type { PortfolioSelectorModel } from './use-portfolio-selector';

interface PortfolioSelectorVariantProps {
  model: PortfolioSelectorModel;
  children: ReactNode;
  className?: string;
  active?: boolean;
}

export function PortfolioSelectorDesktop({ model, children, className, active }: PortfolioSelectorVariantProps) {
  const hasChoices = (model.choices?.length ?? 0) > 0;

  return (
    <Menu opened={model.opened} onChange={model.picker.set} position="bottom-start" radius="md" width={300}>
      <Menu.Target>
        <button type="button" className={className} data-active={active || undefined} aria-current={active ? 'page' : undefined}>
          {children} <IconChevronDown size={16} stroke={1.75} aria-hidden="true" />
        </button>
      </Menu.Target>
      <Menu.Dropdown>
        <PortfolioSelectorStatus
          pending={model.isPending}
          error={model.isError}
          empty={model.isEmpty}
          isFetching={model.isFetching}
          onRetry={() => void model.refetch()}
        />
        {hasChoices && (
          <>
            <div className={styles.menuChoices}>
              {model.choices?.map(({ id, name }) => (
                <Menu.Item
                  key={id}
                  className={id === model.portfolioId ? styles.selectedMenuItem : undefined}
                  renderRoot={(props) => <Link {...props} to="/portfolios/$portfolioId" params={{ portfolioId: id }} />}>
                  <PortfolioChoiceLabel name={name} selected={id === model.portfolioId} />
                </Menu.Item>
              ))}
            </div>
            <Menu.Divider />
          </>
        )}
        <Menu.Item leftSection={<IconPlus size={16} aria-hidden="true" />} onClick={model.createPortfolio}>
          <Trans>Create portfolio</Trans>
        </Menu.Item>
      </Menu.Dropdown>
    </Menu>
  );
}
