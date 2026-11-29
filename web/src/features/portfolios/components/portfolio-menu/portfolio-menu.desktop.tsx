import { Trans, useLingui } from '@lingui/react/macro';
import { ActionIcon, Menu } from '@mantine/core';
import { IconArchive, IconDots } from '@tabler/icons-react';
import styles from './portfolio-menu.module.css';

interface PortfolioMenuDesktopProps {
  opened: boolean;
  onChange: (opened: boolean) => void;
  onArchive: () => void;
}

export function PortfolioMenuDesktop({ opened, onChange, onArchive }: PortfolioMenuDesktopProps) {
  const { t } = useLingui();

  return (
    <Menu opened={opened} onChange={onChange} position="bottom-start">
      <Menu.Target>
        <ActionIcon variant="subtle" className={styles.menuButton} aria-label={t`Portfolio actions`}>
          <IconDots size={19} aria-hidden="true" />
        </ActionIcon>
      </Menu.Target>
      <Menu.Dropdown>
        <Menu.Item color="loss" leftSection={<IconArchive size={16} />} onClick={onArchive}>
          <Trans>Archive portfolio</Trans>
        </Menu.Item>
      </Menu.Dropdown>
    </Menu>
  );
}
