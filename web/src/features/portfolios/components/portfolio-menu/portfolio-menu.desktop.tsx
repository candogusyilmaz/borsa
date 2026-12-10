import { Trans, useLingui } from '@lingui/react/macro';
import { ActionIcon, Menu } from '@mantine/core';
import { IconArchive, IconDots } from '@tabler/icons-react';
import styles from './portfolio-menu.module.css';

interface PortfolioMenuDesktopProps {
  opened: boolean;
  disabled?: boolean;
  onChange: (opened: boolean) => void;
  onArchive: () => void;
}

export function PortfolioMenuDesktop({ opened, disabled, onChange, onArchive }: PortfolioMenuDesktopProps) {
  const { t } = useLingui();

  return (
    <Menu opened={opened} onChange={onChange} position="bottom-start" radius="md">
      <Menu.Target>
        <ActionIcon variant="subtle" color="gray" className={styles.menuButton} disabled={disabled} aria-label={t`Portfolio actions`}>
          <IconDots size={18} aria-hidden="true" />
        </ActionIcon>
      </Menu.Target>
      <Menu.Dropdown>
        <Menu.Item color="loss" leftSection={<IconArchive size={16} aria-hidden="true" />} onClick={onArchive}>
          <Trans>Archive portfolio</Trans>
        </Menu.Item>
      </Menu.Dropdown>
    </Menu>
  );
}
