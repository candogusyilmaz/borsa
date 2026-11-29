import { Trans, useLingui } from '@lingui/react/macro';
import { ActionIcon, Avatar, Button, Stack } from '@mantine/core';
import { IconLogout, IconMoon, IconSun } from '@tabler/icons-react';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import { LanguageSelect } from '~/shared/i18n/language-select';
import styles from './account-menu.module.css';
import type { AccountMenuModel } from './use-account-menu';

export function AccountMenuMobile({ model }: { model: AccountMenuModel }) {
  const { t } = useLingui();
  const themeIcon = model.isDark ? <IconSun size={16} /> : <IconMoon size={16} />;

  return (
    <>
      <ActionIcon size={36} variant="transparent" aria-label={t`Account menu`} aria-haspopup="dialog" onClick={model.open}>
        <Avatar name={model.userName} size={32} radius="xl" classNames={{ placeholder: styles.avatar }} />
      </ActionIcon>
      <ResponsiveOverlay opened={model.opened} onClose={model.close} title={model.displayName}>
        <Stack gap="xs">
          <LanguageSelect showLabel />
          <Button justify="start" variant="subtle" onClick={model.toggleTheme} leftSection={themeIcon}>
            {model.themeLabel}
          </Button>
          <Button justify="start" variant="subtle" color="loss" leftSection={<IconLogout size={16} />} onClick={model.signOut}>
            <Trans>Sign out</Trans>
          </Button>
        </Stack>
      </ResponsiveOverlay>
    </>
  );
}
