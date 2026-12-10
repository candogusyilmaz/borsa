import { Trans, useLingui } from '@lingui/react/macro';
import { ActionIcon, Avatar, Menu } from '@mantine/core';
import { IconLogout, IconMoon, IconSun } from '@tabler/icons-react';
import { LanguageSelect } from '~/shared/i18n/language-select';
import styles from './account-menu.module.css';
import type { AccountMenuModel } from './use-account-menu';

export function AccountMenuDesktop({ model }: { model: AccountMenuModel }) {
  const { t } = useLingui();
  const themeIcon = model.isDark ? <IconSun size={16} aria-hidden="true" /> : <IconMoon size={16} aria-hidden="true" />;

  return (
    <Menu opened={model.opened} onChange={model.setOpened} position="bottom-end" radius="md" width={230}>
      <Menu.Target>
        <ActionIcon size={36} radius="xl" variant="transparent" className={styles.trigger} aria-label={t`Account menu`}>
          <Avatar name={model.userName} size={32} radius="xl" classNames={{ placeholder: styles.avatar }} />
        </ActionIcon>
      </Menu.Target>
      <Menu.Dropdown>
        <Menu.Label className={styles.accountLabel}>{model.displayName}</Menu.Label>
        <div className={styles.language}>
          <LanguageSelect showLabel />
        </div>
        <Menu.Item onClick={model.toggleTheme} leftSection={themeIcon} disabled={model.isSigningOut}>
          {model.themeLabel}
        </Menu.Item>
        <Menu.Divider />
        <Menu.Item
          color="loss"
          leftSection={<IconLogout size={16} aria-hidden="true" />}
          onClick={model.signOut}
          disabled={model.isSigningOut}
          closeMenuOnClick={false}>
          <Trans>Sign out</Trans>
        </Menu.Item>
      </Menu.Dropdown>
    </Menu>
  );
}
