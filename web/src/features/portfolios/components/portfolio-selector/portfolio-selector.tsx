import { Trans, useLingui } from '@lingui/react/macro';
import { Button, Menu } from '@mantine/core';
import { useDisclosure } from '@mantine/hooks';
import { IconCheck, IconChevronDown, IconPlus } from '@tabler/icons-react';
import { Link, useParams } from '@tanstack/react-router';
import type { ReactNode } from 'react';
import { $api } from '~/api/openapi';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import { CreatePortfolioModal } from '../../workflows/create-portfolio-button';
import styles from './portfolio-selector.module.css';

interface PortfolioSelectorProps {
  children: ReactNode;
  className?: string;
  active?: boolean;
}

export function PortfolioSelector({ children, className, active }: PortfolioSelectorProps) {
  const { t } = useLingui();
  const isMobile = useIsMobile();
  const { portfolioId } = useParams({ strict: false });
  const [opened, picker] = useDisclosure();
  const [creating, creation] = useDisclosure();
  const portfolios = $api.useQuery('get', '/api/portfolios', {}, { enabled: opened });
  const choices = portfolios.data;

  function createPortfolio() {
    picker.close();
    creation.open();
  }

  const modal = <CreatePortfolioModal opened={creating} close={creation.close} />;
  const status = <PortfolioStatus pending={portfolios.isPending} error={portfolios.isError} empty={choices?.length === 0} />;

  if (isMobile) {
    return (
      <>
        <button
          type="button"
          className={className}
          data-active={active || undefined}
          aria-current={active ? 'page' : undefined}
          onClick={picker.open}
          aria-expanded={opened}
          aria-haspopup="dialog">
          {children}
        </button>
        <ResponsiveOverlay opened={opened} onClose={picker.close} title={t`Portfolios`}>
          {status}
          <ul className={styles.choices}>
            {choices?.map(({ id, name }) => (
              <li key={id}>
                <Link to="/portfolios/$portfolioId" params={{ portfolioId: id }} className={styles.choice} onClick={picker.close}>
                  <Choice name={name} selected={id === portfolioId} />
                </Link>
              </li>
            ))}
          </ul>
          <Button variant="default" fullWidth leftSection={<IconPlus size={16} />} onClick={createPortfolio}>
            <Trans>Create portfolio</Trans>
          </Button>
        </ResponsiveOverlay>
        {modal}
      </>
    );
  }

  return (
    <>
      <Menu opened={opened} onChange={picker.set} position="bottom-start" width={300}>
        <Menu.Target>
          <button type="button" className={className} data-active={active || undefined} aria-current={active ? 'page' : undefined}>
            {children} <IconChevronDown size={15} aria-hidden="true" />
          </button>
        </Menu.Target>
        <Menu.Dropdown>
          {status}
          <div className={styles.menuChoices}>
            {choices?.map(({ id, name }) => (
              <Menu.Item key={id} renderRoot={(props) => <Link {...props} to="/portfolios/$portfolioId" params={{ portfolioId: id }} />}>
                <Choice name={name} selected={id === portfolioId} />
              </Menu.Item>
            ))}
          </div>
          <Menu.Divider />
          <Menu.Item leftSection={<IconPlus size={16} />} onClick={createPortfolio}>
            <Trans>Create portfolio</Trans>
          </Menu.Item>
        </Menu.Dropdown>
      </Menu>
      {modal}
    </>
  );
}

function PortfolioStatus({ pending, error, empty }: { pending: boolean; error: boolean; empty: boolean }) {
  if (pending)
    return (
      <output className={styles.status}>
        <Trans>Loading portfolios…</Trans>
      </output>
    );
  if (error)
    return (
      <p className={styles.status} role="alert">
        <Trans>Could not load portfolios.</Trans>
      </p>
    );
  if (empty)
    return (
      <p className={styles.status}>
        <Trans>No portfolios yet.</Trans>
      </p>
    );
  return null;
}

function Choice({ name, selected }: { name: string; selected: boolean }) {
  const { t } = useLingui();
  return (
    <span className={styles.choiceContent}>
      <span className={styles.choiceName}>
        <strong>{name}</strong>
        {selected && <IconCheck size={15} aria-label={t`Current portfolio`} />}
      </span>
    </span>
  );
}
